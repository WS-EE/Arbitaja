package com.arbitaja.backend.scoring.adapter.out.persistence;

import com.arbitaja.backend.common.persistence.NativeValues;

import com.arbitaja.backend.scoring.core.domain.model.HistoryFilter;
import com.arbitaja.backend.scoring.core.domain.model.HistoryFilterOptions;
import com.arbitaja.backend.scoring.core.domain.model.HistorySummary;
import com.arbitaja.backend.scoring.core.domain.model.NamedRef;
import com.arbitaja.backend.scoring.core.domain.model.ScoreChange;
import com.arbitaja.backend.scoring.core.domain.model.ScoreOutput;
import com.arbitaja.backend.scoring.core.domain.model.ScoringCompetition;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryRow;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringHistoryArchivePort;
import com.arbitaja.backend.scoring.core.port.out.history.ScoringHistoryTableQueryPort;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.arbitaja.backend.common.persistence.NativeValues.bool;
import static com.arbitaja.backend.common.persistence.NativeValues.decimal;
import static com.arbitaja.backend.common.persistence.NativeValues.instant;
import static com.arbitaja.backend.common.persistence.NativeValues.intArray;
import static com.arbitaja.backend.common.persistence.NativeValues.integer;
import static com.arbitaja.backend.common.persistence.NativeValues.longValue;
import static com.arbitaja.backend.common.persistence.NativeValues.text;
import static com.arbitaja.backend.common.persistence.NativeValues.timestamp;
import static com.arbitaja.backend.common.persistence.NativeValues.uuid;

/**
 * The score history table, the Score changes view and the archive table (spec 0024), in native SQL:
 * the table unions live and deleted rows, and moving rows with their correction chains has to be one
 * statement so the count is exact. Filters are added to the SQL only when set, so no parameter is ever
 * bound without a type.
 */
@Component
@RequiredArgsConstructor
public class ScoringHistoryTablePersistenceAdapter implements ScoringHistoryTableQueryPort, ScoringHistoryArchivePort {

    /**
     * How a competitor is shown (spec 0034): as this competition shows them, from the database views that hold the
     * display-name rule; a competitor no longer in the competition by their current data.
     */
    private static final String COMPETITOR_NAME = "COALESCE(ccp.display_name, cp.display_name)";
    private static final String COMPETITOR_JOINS = """
        LEFT JOIN competition_competitor_person ccp ON ccp.competitor_id = %1$s AND ccp.competition_id = :competitionId
        LEFT JOIN competitor_person cp ON cp.competitor_id = %1$s
        """;
    private static final String NOT_REPLACED = "NOT EXISTS (SELECT 1 FROM scoring_history r WHERE r.replaces_id = %s.id)";

    private static final String LIVE_ROWS = """
        SELECT sh.id, sh.created_at, sh.competitor_id, sh.scoring_criteria_id, sh.points_given, sh.added_by_user_id,
               sh.replaces_id, sh.corrected_at, sh.scoring_check_id,
               (SELECT r.id FROM scoring_history r WHERE r.replaces_id = sh.id) AS replaced_by_id,
               false AS deleted, CAST(NULL AS timestamptz) AS deleted_at, CAST(NULL AS integer) AS deleted_by_user_id,
               sh.reason, CAST(NULL AS uuid) AS deletion_batch_id
        FROM scoring_history sh WHERE sh.competition_id = :competitionId
        """;
    private static final String DELETED_ROWS = """
        UNION ALL
        SELECT d.id, d.created_at, d.competitor_id, d.scoring_criteria_id, d.points_given, d.added_by_user_id,
               d.replaces_id, d.corrected_at, d.scoring_check_id,
               (SELECT r.id FROM scoring_history_deleted r WHERE r.replaces_id = d.id),
               true, d.deleted_at, d.deleted_by_user_id, d.reason, d.deletion_batch_id
        FROM scoring_history_deleted d WHERE d.competition_id = :competitionId
        """;

    private static final String ARCHIVE_COLUMNS = "id, competition_id, competitor_id, scoring_criteria_id, points_given, "
        + "result, created_at, added_by_user_id, scoring_host_id, replaces_id, corrected_at, scoring_check_id, "
        + "result_stderr, check_run_id, check_run_started_at, reason";

    /** A row counts as having check output when it came from a check or kept a run (spec 0035). */
    private static final String HAS_OUTPUT =
        "(%1$s.scoring_check_id IS NOT NULL OR %1$s.check_run_id IS NOT NULL OR %1$s.result IS NOT NULL)";

    /**
     * For each of {@code :ids}, the nearest row up its correction chain (itself first) that has output, live and
     * deleted rows alike: {@code start_id, id, depth}.
     */
    private static final String OUTPUT_SOURCES = """
        WITH RECURSIVE all_rows AS (
            SELECT id, replaces_id, scoring_check_id, check_run_id, result FROM scoring_history
            WHERE competition_id = :competitionId
            UNION ALL
            SELECT id, replaces_id, scoring_check_id, check_run_id, result FROM scoring_history_deleted
            WHERE competition_id = :competitionId
        ), up(start_id, id, replaces_id, has_output, depth) AS (
            SELECT a.id, a.id, a.replaces_id, %1$s, 0 FROM all_rows a WHERE a.id = ANY(CAST(:ids AS integer[]))
            UNION ALL
            SELECT up.start_id, p.id, p.replaces_id, %2$s, up.depth + 1
            FROM up JOIN all_rows p ON p.id = up.replaces_id
            WHERE NOT up.has_output
        )
        SELECT DISTINCT ON (start_id) start_id, id FROM up WHERE has_output ORDER BY start_id, depth
        """.formatted(HAS_OUTPUT.formatted("a"), HAS_OUTPUT.formatted("p"));
    private static final String RETURNED_COLUMNS = "id, competition_id, competitor_id, scoring_criteria_id, points_given, "
        + "created_at, added_by_user_id, replaces_id, corrected_at";

    private final EntityManager entityManager;
    private final ObjectMapper objectMapper;

    // ---------------------------------------------------------------- history table

    @Override
    public Page<ScoringHistoryRow> findRows(@NonNull ScoringCompetition competition, @NonNull HistoryFilter filter,
                                            @NonNull Pageable pageable) {
        Integer competitionId = competition.getId();
        String source = "(" + LIVE_ROWS + (filter.includeDeleted() ? DELETED_ROWS : "") + ") t";
        Conditions where = new Conditions();
        if (!filter.includeReplaced()) {
            where.add("t.replaced_by_id IS NULL");
        }
        addRowFilters(where, "t", filter);
        if (filter.batchId() != null) {
            where.add("t.id IN (SELECT br.row_id FROM scoring_history_change_batch_row br WHERE br.batch_id = :batchId)",
                "batchId", filter.batchId());
        }

        Query count = entityManager.createNativeQuery("SELECT COUNT(*) FROM " + source + where.sql());
        count.setParameter("competitionId", competitionId);
        where.bind(count);
        long total = longValue(count.getSingleResult());

        String sql = """
            SELECT t.id, t.created_at, t.competitor_id, %s AS competitor_name,
                   EXISTS (SELECT 1 FROM competitor_competition cc
                           WHERE cc.competition_id = :competitionId AND cc.competitor_id = t.competitor_id),
                   t.scoring_criteria_id, sc.name, sc.total_points,
                   EXISTS (SELECT 1 FROM competition_scoring_criteria csc
                           WHERE csc.competition_id = :competitionId AND csc.criteria_id = t.scoring_criteria_id),
                   t.points_given, u.username, t.replaces_id, t.replaced_by_id, t.corrected_at,
                   t.deleted, t.deleted_at, du.username, t.scoring_check_id, t.reason, db.reason,
                   (NOT t.deleted AND t.replaced_by_id IS NULL AND t.id = (
                       SELECT l.id FROM scoring_history l
                       WHERE l.competition_id = :competitionId AND l.competitor_id = t.competitor_id
                         AND l.scoring_criteria_id = t.scoring_criteria_id
                         AND NOT EXISTS (SELECT 1 FROM scoring_history r2 WHERE r2.replaces_id = l.id)
                       ORDER BY l.created_at DESC, l.id DESC LIMIT 1)) AS current
            FROM %s
            %s
            LEFT JOIN scoring_criteria sc ON sc.id = t.scoring_criteria_id
            LEFT JOIN "user" u ON u.id = t.added_by_user_id
            LEFT JOIN "user" du ON du.id = t.deleted_by_user_id
            LEFT JOIN scoring_history_change_batch db ON db.id = t.deletion_batch_id
            %s
            ORDER BY t.created_at DESC, t.id DESC
            """.formatted(COMPETITOR_NAME, source, COMPETITOR_JOINS.formatted("t.competitor_id"), where.sql());
        Query rows = entityManager.createNativeQuery(sql);
        rows.setParameter("competitionId", competitionId);
        where.bind(rows);
        rows.setFirstResult((int) pageable.getOffset());
        rows.setMaxResults(pageable.getPageSize());

        List<ScoringHistoryRow> content = new ArrayList<>();
        for (Object result : rows.getResultList()) {
            Object[] r = (Object[]) result;
            Instant scoreTime = instant(r[1]);
            content.add(ScoringHistoryRow.builder()
                .id(integer(r[0]))
                .scoreTime(scoreTime)
                .competitorId(integer(r[2]))
                .competitorName(text(r[3]))
                .competitorEnrolled(bool(r[4]))
                .criterionId(integer(r[5]))
                .criterionName(text(r[6]))
                .totalPoints(decimal(r[7]))
                .criterionLinked(bool(r[8]))
                .points(decimal(r[9]))
                .recordedBy(text(r[10]))
                .replacesId(integer(r[11]))
                .replacedById(integer(r[12]))
                .correctedAt(instant(r[13]))
                .deleted(bool(r[14]))
                .deletedAt(instant(r[15]))
                .deletedBy(text(r[16]))
                .scoringCheckId(integer(r[17]))
                .reason(text(r[18]))
                .deletionReason(text(r[19]))
                .current(bool(r[20]))
                .outsideCompetitionTime(competition.isOutsideCompetitionTime(scoreTime))
                .build());
        }
        Map<Integer, Integer> sources = outputSources(competitionId,
            content.stream().map(ScoringHistoryRow::id).toList());
        content.replaceAll(row -> row.toBuilder().outputScoreId(sources.get(row.id())).build());
        return new PageImpl<>(content, pageable, total);
    }

    @Override
    public HistorySummary summarize(@NonNull Integer competitionId, @NonNull HistoryFilter filter) {
        Conditions where = new Conditions();
        where.add(NOT_REPLACED.formatted("sh"));
        addRowFilters(where, "sh", filter);
        String from = " FROM scoring_history sh WHERE sh.competition_id = :competitionId" + where.andSql();

        Query totals = entityManager.createNativeQuery("SELECT COUNT(*), MIN(sh.created_at), MAX(sh.created_at)" + from);
        totals.setParameter("competitionId", competitionId);
        where.bind(totals);
        Object[] t = (Object[]) totals.getSingleResult();

        Query competitors = entityManager.createNativeQuery("""
            SELECT cp.competitor_id, %s, ccp.membership_id IS NOT NULL
            FROM competitor_person cp
            LEFT JOIN competition_competitor_person ccp
                   ON ccp.competitor_id = cp.competitor_id AND ccp.competition_id = :competitionId
            WHERE cp.competitor_id IN (SELECT sh.competitor_id %s)
            ORDER BY 2, 1
            """.formatted(COMPETITOR_NAME, from));
        competitors.setParameter("competitionId", competitionId);
        where.bind(competitors);

        Query criteria = entityManager.createNativeQuery("""
            SELECT sc.id, sc.name,
                   EXISTS (SELECT 1 FROM competition_scoring_criteria csc WHERE csc.competition_id = :competitionId AND csc.criteria_id = sc.id)
            FROM scoring_criteria sc
            WHERE sc.id IN (SELECT sh.scoring_criteria_id %s)
            ORDER BY 2, 1
            """.formatted(from));
        criteria.setParameter("competitionId", competitionId);
        where.bind(criteria);

        return new HistorySummary(longValue(t[0]), refs(competitors.getResultList()), refs(criteria.getResultList()),
            instant(t[1]), instant(t[2]));
    }

    @Override
    public HistoryFilterOptions filterOptions(@NonNull Integer competitionId) {
        Query competitors = entityManager.createNativeQuery("""
            SELECT cp.competitor_id, %s, ccp.membership_id IS NOT NULL
            FROM competitor_person cp
            LEFT JOIN competition_competitor_person ccp
                   ON ccp.competitor_id = cp.competitor_id AND ccp.competition_id = :competitionId
            WHERE cp.competitor_id IN (SELECT competitor_id FROM competitor_competition WHERE competition_id = :competitionId
                           UNION SELECT competitor_id FROM scoring_history WHERE competition_id = :competitionId
                           UNION SELECT competitor_id FROM scoring_history_deleted WHERE competition_id = :competitionId)
            ORDER BY 2, 1
            """.formatted(COMPETITOR_NAME));
        competitors.setParameter("competitionId", competitionId);
        Query criteria = entityManager.createNativeQuery("""
            SELECT sc.id, sc.name,
                   EXISTS (SELECT 1 FROM competition_scoring_criteria csc WHERE csc.competition_id = :competitionId AND csc.criteria_id = sc.id),
                   sc.total_points, sc.is_manual
            FROM scoring_criteria sc
            WHERE sc.id IN (SELECT criteria_id FROM competition_scoring_criteria WHERE competition_id = :competitionId
                            UNION SELECT scoring_criteria_id FROM scoring_history WHERE competition_id = :competitionId
                            UNION SELECT scoring_criteria_id FROM scoring_history_deleted WHERE competition_id = :competitionId)
            ORDER BY 2, 1
            """);
        criteria.setParameter("competitionId", competitionId);
        return new HistoryFilterOptions(refs(competitors.getResultList()), refs(criteria.getResultList()));
    }

    @Override
    public Optional<ScoreOutput> findOutput(@NonNull Integer competitionId, @NonNull Integer scoreId) {
        boolean exists = !entityManager.createNativeQuery("""
                SELECT 1 FROM scoring_history WHERE id = :id AND competition_id = :competitionId
                UNION ALL
                SELECT 1 FROM scoring_history_deleted WHERE id = :id AND competition_id = :competitionId""")
            .setParameter("id", scoreId)
            .setParameter("competitionId", competitionId)
            .getResultList().isEmpty();
        if (!exists) {
            return Optional.empty();
        }
        Integer sourceId = outputSources(competitionId, List.of(scoreId)).get(scoreId);
        if (sourceId == null) {
            return Optional.of(ScoreOutput.none(scoreId));
        }
        Object[] r = (Object[]) entityManager.createNativeQuery("""
                SELECT result, result_stderr, check_run_id, check_run_started_at FROM scoring_history WHERE id = :id
                UNION ALL
                SELECT result, result_stderr, check_run_id, check_run_started_at FROM scoring_history_deleted
                WHERE id = :id""")
            .setParameter("id", sourceId)
            .getResultList().getFirst();
        UUID runId = uuid(r[2]);
        return Optional.of(new ScoreOutput(scoreId, sourceId.equals(scoreId) ? null : sourceId, text(r[0]),
            text(r[1]), runId != null, runId, instant(r[3])));
    }

    /** Row id → the row whose output it shows, for the rows that have some (see {@link #OUTPUT_SOURCES}). */
    private Map<Integer, Integer> outputSources(Integer competitionId, Collection<Integer> ids) {
        Map<Integer, Integer> sources = new HashMap<>();
        if (ids.isEmpty()) {
            return sources;
        }
        for (Object result : entityManager.createNativeQuery(OUTPUT_SOURCES)
            .setParameter("competitionId", competitionId)
            .setParameter("ids", intArray(ids))
            .getResultList()) {
            Object[] r = (Object[]) result;
            sources.put(integer(r[0]), integer(r[1]));
        }
        return sources;
    }

    // ---------------------------------------------------------------- Score changes

    @Override
    public Page<ScoreChange> findChanges(@NonNull Integer competitionId, Integer competitorId, Integer criterionId,
                                         String person, @NonNull Pageable pageable) {
        String source = """
            (SELECT 'CORRECTED' AS kind, sh.corrected_at AS at, sh.added_by_user_id AS actor_id, sh.id AS row_id,
                    sh.replaces_id, sh.created_at AS score_time, sh.competitor_id, sh.scoring_criteria_id,
                    o.points_given AS old_points, sh.points_given AS new_points, o.added_by_user_id AS original_actor_id,
                    CAST(NULL AS uuid) AS batch_id, CAST(NULL AS text) AS filter, CAST(NULL AS integer) AS row_count,
                    sh.reason
             FROM scoring_history sh JOIN scoring_history o ON o.id = sh.replaces_id
             WHERE sh.competition_id = :competitionId
             UNION ALL
             SELECT 'CORRECTED', d.corrected_at, d.added_by_user_id, d.id, d.replaces_id, d.created_at, d.competitor_id,
                    d.scoring_criteria_id, o.points_given, d.points_given, o.added_by_user_id, NULL, NULL, NULL, d.reason
             FROM scoring_history_deleted d JOIN scoring_history_deleted o ON o.id = d.replaces_id
             WHERE d.competition_id = :competitionId
             UNION ALL
             SELECT UPPER(b.kind), b.created_at, b.user_id, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL,
                    b.id, CAST(b.filter AS text), b.row_count, b.reason
             FROM scoring_history_change_batch b
             WHERE b.competition_id = :competitionId) x
            LEFT JOIN "user" u ON u.id = x.actor_id
            """;
        String batchHasRowWith = """
            EXISTS (SELECT 1 FROM scoring_history_change_batch_row br
                    LEFT JOIN scoring_history h ON h.id = br.row_id
                    LEFT JOIN scoring_history_deleted hd ON hd.id = br.row_id
                    WHERE br.batch_id = x.batch_id AND COALESCE(h.%1$s, hd.%1$s) = :%2$s)""";
        Conditions where = new Conditions();
        if (competitorId != null) {
            where.add("(x.competitor_id = :competitorId OR (x.batch_id IS NOT NULL AND "
                + batchHasRowWith.formatted("competitor_id", "competitorId") + "))", "competitorId", competitorId);
        }
        if (criterionId != null) {
            where.add("(x.scoring_criteria_id = :criterionId OR (x.batch_id IS NOT NULL AND "
                + batchHasRowWith.formatted("scoring_criteria_id", "criterionId") + "))", "criterionId", criterionId);
        }
        if (person != null) {
            where.add("LOWER(u.username) = LOWER(:person)", "person", person);
        }

        Query count = entityManager.createNativeQuery("SELECT COUNT(*) FROM " + source + where.sql());
        count.setParameter("competitionId", competitionId);
        where.bind(count);
        long total = longValue(count.getSingleResult());

        Query rows = entityManager.createNativeQuery("""
            SELECT x.kind, x.at, u.username, x.row_id, x.replaces_id, x.score_time, x.competitor_id, %s,
                   x.scoring_criteria_id, sc.name, x.old_points, x.new_points, ou.username, x.batch_id, x.filter, x.row_count, x.reason
            FROM %s
            LEFT JOIN "user" ou ON ou.id = x.original_actor_id
            %s
            LEFT JOIN scoring_criteria sc ON sc.id = x.scoring_criteria_id
            %s
            ORDER BY x.at DESC NULLS LAST, x.row_id DESC NULLS LAST
            """.formatted(COMPETITOR_NAME, source, COMPETITOR_JOINS.formatted("x.competitor_id"), where.sql()));
        rows.setParameter("competitionId", competitionId);
        where.bind(rows);
        rows.setFirstResult((int) pageable.getOffset());
        rows.setMaxResults(pageable.getPageSize());

        List<ScoreChange> content = new ArrayList<>();
        for (Object result : rows.getResultList()) {
            Object[] r = (Object[]) result;
            content.add(ScoreChange.builder()
                .kind(ScoreChange.Kind.valueOf(text(r[0])))
                .at(instant(r[1]))
                .by(text(r[2]))
                .rowId(integer(r[3]))
                .replacesId(integer(r[4]))
                .scoreTime(instant(r[5]))
                .competitorId(integer(r[6]))
                .competitorName(text(r[7]))
                .criterionId(integer(r[8]))
                .criterionName(text(r[9]))
                .oldPoints(decimal(r[10]))
                .newPoints(decimal(r[11]))
                .originalRecordedBy(text(r[12]))
                .batchId(uuid(r[13]))
                .filter(parseFilter(text(r[14])))
                .rowCount(integer(r[15]))
                .reason(text(r[16]))
                .build());
        }
        return new PageImpl<>(content, pageable, total);
    }

    // ---------------------------------------------------------------- archive

    @Override
    public List<Integer> lockMatchingRows(@NonNull Integer competitionId, @NonNull HistoryFilter filter) {
        Conditions where = new Conditions();
        where.add(NOT_REPLACED.formatted("sh"));
        addRowFilters(where, "sh", filter);
        Query query = entityManager.createNativeQuery("SELECT sh.id FROM scoring_history sh WHERE sh.competition_id = :competitionId"
            + where.andSql() + " ORDER BY sh.id FOR UPDATE");
        query.setParameter("competitionId", competitionId);
        where.bind(query);
        return ids(query.getResultList());
    }

    @Override
    public List<Integer> lockRows(@NonNull Integer competitionId, @NonNull Collection<Integer> ids) {
        return ids(entityManager.createNativeQuery("""
                SELECT sh.id FROM scoring_history sh
                WHERE sh.competition_id = :competitionId AND sh.id = ANY(CAST(:ids AS integer[]))
                  AND NOT EXISTS (SELECT 1 FROM scoring_history r WHERE r.replaces_id = sh.id)
                ORDER BY sh.id FOR UPDATE""")
            .setParameter("competitionId", competitionId)
            .setParameter("ids", intArray(ids))
            .getResultList());
    }

    @Override
    public boolean exceedsMaximumAfterMove(@NonNull Collection<Integer> movedIds) {
        // Old databases can contain scores above the current maximum. Check only the affected pairs.
        return !entityManager.createNativeQuery("""
                WITH affected AS (
                    SELECT competition_id, competitor_id, scoring_criteria_id
                    FROM scoring_history_deleted WHERE id = ANY(CAST(:ids AS integer[]))
                    UNION
                    SELECT competition_id, competitor_id, scoring_criteria_id
                    FROM scoring_history WHERE id = ANY(CAST(:ids AS integer[]))
                )
                SELECT 1 FROM affected a
                JOIN scoring_criteria c ON c.id = a.scoring_criteria_id
                JOIN scoring_history h ON h.competition_id = a.competition_id
                  AND h.competitor_id = a.competitor_id AND h.scoring_criteria_id = a.scoring_criteria_id
                WHERE h.points_given > c.total_points
                  AND NOT EXISTS (SELECT 1 FROM scoring_history r WHERE r.replaces_id = h.id)
                LIMIT 1""")
            .setParameter("ids", intArray(movedIds))
            .getResultList().isEmpty();
    }

    @Override
    public List<ScoringHistoryEntry> moveChainsToArchive(@NonNull Collection<Integer> chainHeadIds, @NonNull UUID batchId,
                                                         Integer deletedByUserId, @NonNull Instant deletedAt) {
        entityManager.flush();
        Query move = entityManager.createNativeQuery("""
                WITH RECURSIVE chain(id, replaces_id) AS (
                    SELECT id, replaces_id FROM scoring_history WHERE id = ANY(CAST(:ids AS integer[]))
                    UNION
                    SELECT s.id, s.replaces_id FROM scoring_history s JOIN chain c ON s.id = c.replaces_id
                ), moved AS (
                    DELETE FROM scoring_history WHERE id IN (SELECT id FROM chain) RETURNING *
                )
                INSERT INTO scoring_history_deleted (%1$s, deleted_at, deleted_by_user_id, deletion_batch_id)
                SELECT %1$s, :deletedAt, CAST(:deletedBy AS integer), :batchId FROM moved
                RETURNING %2$s""".formatted(ARCHIVE_COLUMNS, RETURNED_COLUMNS))
            .setParameter("ids", intArray(chainHeadIds))
            .setParameter("deletedAt", deletedAt)
            .setParameter("deletedBy", deletedByUserId)
            .setParameter("batchId", batchId);
        List<ScoringHistoryEntry> moved = entries(move.getResultList());
        entityManager.clear();
        return moved;
    }

    @Override
    public List<Integer> lockDeletedChains(@NonNull Integer competitionId, @NonNull Collection<Integer> ids) {
        return ids(entityManager.createNativeQuery("""
                WITH RECURSIVE members(id) AS (
                    SELECT id FROM scoring_history_deleted
                    WHERE competition_id = :competitionId AND id = ANY(CAST(:ids AS integer[]))
                    UNION
                    SELECT d.id FROM members m
                    JOIN scoring_history_deleted cur ON cur.id = m.id
                    JOIN scoring_history_deleted d ON d.replaces_id = cur.id OR d.id = cur.replaces_id
                )
                SELECT d.id FROM scoring_history_deleted d JOIN members m ON m.id = d.id
                WHERE d.competition_id = :competitionId ORDER BY d.id FOR UPDATE OF d""")
            .setParameter("competitionId", competitionId)
            .setParameter("ids", intArray(ids))
            .getResultList());
    }

    @Override
    public List<ScoringHistoryEntry> restoreFromArchive(@NonNull Collection<Integer> ids) {
        entityManager.flush();
        List<ScoringHistoryEntry> restored = entries(entityManager.createNativeQuery("""
                WITH moved AS (
                    DELETE FROM scoring_history_deleted WHERE id = ANY(CAST(:ids AS integer[])) RETURNING *
                )
                INSERT INTO scoring_history (%1$s)
                SELECT %1$s FROM moved
                RETURNING %2$s""".formatted(ARCHIVE_COLUMNS, RETURNED_COLUMNS))
            .setParameter("ids", intArray(ids))
            .getResultList());
        entityManager.clear();
        return restored;
    }

    @Override
    public void recordBatch(@NonNull UUID batchId, @NonNull Integer competitionId, @NonNull String kind,
                            Map<String, Object> filter, String reason, Integer userId, @NonNull Instant at,
                            @NonNull Collection<Integer> rowIds) {
        entityManager.createNativeQuery("""
                INSERT INTO scoring_history_change_batch
                  (id, competition_id, kind, filter, row_count, user_id, created_at, reason)
                VALUES (:id, :competitionId, :kind, CAST(:filter AS jsonb), :rowCount, CAST(:userId AS integer), :at,
                        CAST(:reason AS text))""")
            .setParameter("id", batchId)
            .setParameter("competitionId", competitionId)
            .setParameter("kind", kind)
            .setParameter("filter", objectMapper.writeValueAsString(filter == null ? Map.of() : filter))
            .setParameter("rowCount", rowIds.size())
            .setParameter("userId", userId)
            .setParameter("at", at)
            .setParameter("reason", reason)
            .executeUpdate();
        entityManager.createNativeQuery("""
                INSERT INTO scoring_history_change_batch_row (batch_id, row_id)
                SELECT :id, unnest(CAST(:ids AS integer[]))""")
            .setParameter("id", batchId)
            .setParameter("ids", intArray(rowIds))
            .executeUpdate();
    }

    // ---------------------------------------------------------------- helpers

    private static void addRowFilters(Conditions where, String alias, HistoryFilter filter) {
        if (filter.competitorId() != null) {
            where.add(alias + ".competitor_id = :competitorId", "competitorId", filter.competitorId());
        }
        if (filter.criterionId() != null) {
            where.add(alias + ".scoring_criteria_id = :criterionId", "criterionId", filter.criterionId());
        }
        if (filter.from() != null) {
            where.add(alias + ".created_at >= :from", "from", Timestamp.from(filter.from()));
        }
        if (filter.to() != null) {
            where.add(alias + ".created_at <= :to", "to", Timestamp.from(filter.to()));
        }
    }

    private static List<Integer> ids(List<?> rows) {
        return rows.stream().map(NativeValues::integer).toList();
    }

    private static List<NamedRef> refs(List<?> rows) {
        List<NamedRef> refs = new ArrayList<>();
        for (Object row : rows) {
            Object[] r = (Object[]) row;
            refs.add(new NamedRef(integer(r[0]), text(r[1]), bool(r[2]),
                r.length > 3 ? NativeValues.decimal(r[3]) : null,
                r.length > 4 && r[4] != null ? bool(r[4]) : null));
        }
        return refs;
    }

    private static List<ScoringHistoryEntry> entries(List<?> rows) {
        List<ScoringHistoryEntry> entries = new ArrayList<>();
        for (Object row : rows) {
            Object[] r = (Object[]) row;
            entries.add(ScoringHistoryEntry.builder()
                .id(integer(r[0]))
                .competitionId(integer(r[1]))
                .competitorId(integer(r[2]))
                .scoringCriterionId(integer(r[3]))
                .pointsGiven(decimal(r[4]))
                .createdAt(timestamp(r[5]))
                .addedByUserId(integer(r[6]))
                .replacesId(integer(r[7]))
                .correctedAt(instant(r[8]))
                .build());
        }
        entries.sort((a, b) -> Integer.compare(a.getId(), b.getId()));
        return entries;
    }

    private Map<String, Object> parseFilter(String json) {
        if (json == null) {
            return null;
        }
        return objectMapper.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() {
        });
    }

    /** WHERE conditions with their parameters. */
    private static final class Conditions {
        private final List<String> conditions = new ArrayList<>();
        private final Map<String, Object> parameters = new LinkedHashMap<>();

        void add(String condition) {
            conditions.add(condition);
        }

        void add(String condition, String parameter, Object value) {
            conditions.add(condition);
            parameters.put(parameter, value);
        }

        String sql() {
            return conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);
        }

        String andSql() {
            return conditions.isEmpty() ? "" : " AND " + String.join(" AND ", conditions);
        }

        void bind(Query query) {
            parameters.forEach(query::setParameter);
        }
    }
}
