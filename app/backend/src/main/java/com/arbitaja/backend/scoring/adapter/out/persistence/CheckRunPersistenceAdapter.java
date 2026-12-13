package com.arbitaja.backend.scoring.adapter.out.persistence;

import com.arbitaja.backend.common.persistence.NativeValues;
import com.arbitaja.backend.scoring.core.domain.model.check.CheckRun;
import com.arbitaja.backend.scoring.core.domain.model.check.Outcome;
import com.arbitaja.backend.scoring.core.port.out.check.CheckRunRepositoryPort;
import jakarta.persistence.EntityManager;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.Optional;
import java.util.UUID;

import static com.arbitaja.backend.common.persistence.NativeValues.decimal;
import static com.arbitaja.backend.common.persistence.NativeValues.instant;
import static com.arbitaja.backend.common.persistence.NativeValues.integer;
import static com.arbitaja.backend.common.persistence.NativeValues.text;
import static com.arbitaja.backend.common.persistence.NativeValues.uuid;

/**
 * The latest run per check and competitor (spec 0023), one upsert on the unique (check, competitor).
 */
@Component
@RequiredArgsConstructor
public class CheckRunPersistenceAdapter implements CheckRunRepositoryPort {

    private static final String RUNS = """
        SELECT r.check_id, k.criterion_id, r.competitor_id, r.agent_id, r.run_id, r.outcome, r.points, r.stdout, r.stderr,
               r.started_at, r.received_at, r.duration_ms
        FROM scoring_check_run r JOIN scoring_check k ON k.id = r.check_id
        """;

    private final EntityManager entityManager;

    @Override
    public Optional<CheckRun> find(@NonNull Integer checkId, @NonNull Integer competitorId) {
        List<?> rows = entityManager.createNativeQuery(RUNS + " WHERE r.check_id = :checkId AND r.competitor_id = :competitorId")
            .setParameter("checkId", checkId)
            .setParameter("competitorId", competitorId)
            .getResultList();
        return rows.stream().findFirst().map(row -> run((Object[]) row));
    }

    @Override
    public boolean existsRunId(@NonNull UUID runId) {
        return !entityManager.createNativeQuery("SELECT 1 FROM scoring_check_run WHERE run_id = :runId")
            .setParameter("runId", runId)
            .getResultList().isEmpty();
    }

    @Override
    public List<RunStart> findRunStarts(@NonNull Integer competitionId) {
        List<?> rows = entityManager.createNativeQuery("""
                SELECT r.check_id, r.competitor_id, r.started_at
                FROM scoring_check_run r JOIN scoring_check k ON k.id = r.check_id
                WHERE k.competition_id = :competitionId""")
            .setParameter("competitionId", competitionId)
            .getResultList();
        return rows.stream().map(row -> (Object[]) row)
            .map(row -> new RunStart(integer(row[0]), integer(row[1]), instant(row[2])))
            .toList();
    }

    @Override
    public Set<UUID> findExistingRunIds(@NonNull Collection<UUID> runIds) {
        if (runIds.isEmpty()) {
            return Set.of();
        }
        List<?> rows = entityManager.createNativeQuery("SELECT run_id FROM scoring_check_run WHERE run_id IN (:runIds)")
            .setParameter("runIds", runIds)
            .getResultList();
        return rows.stream().map(NativeValues::uuid).collect(Collectors.toSet());
    }

    @Override
    public void saveLatest(@NonNull CheckRun run) {
        entityManager.createNativeQuery("""
                INSERT INTO scoring_check_run (check_id, competitor_id, agent_id, run_id, outcome, points, stdout, stderr,
                                               started_at, received_at, duration_ms)
                VALUES (:checkId, :competitorId, CAST(:agentId AS integer), :runId, :outcome, CAST(:points AS float8),
                        :stdout, :stderr, :startedAt, :receivedAt, CAST(:duration AS integer))
                ON CONFLICT (check_id, competitor_id) DO UPDATE SET
                    agent_id = EXCLUDED.agent_id, run_id = EXCLUDED.run_id, outcome = EXCLUDED.outcome,
                    points = EXCLUDED.points, stdout = EXCLUDED.stdout, stderr = EXCLUDED.stderr,
                    started_at = EXCLUDED.started_at, received_at = EXCLUDED.received_at,
                    duration_ms = EXCLUDED.duration_ms
                """)
            .setParameter("checkId", run.getCheckId())
            .setParameter("competitorId", run.getCompetitorId())
            .setParameter("agentId", run.getAgentId())
            .setParameter("runId", run.getRunId())
            .setParameter("outcome", run.getOutcome().value())
            .setParameter("points", run.getPoints())
            .setParameter("stdout", run.getStdout())
            .setParameter("stderr", run.getStderr())
            .setParameter("startedAt", Timestamp.from(run.getStartedAt()))
            .setParameter("receivedAt", Timestamp.from(run.getReceivedAt()))
            .setParameter("duration", run.getDurationMs())
            .executeUpdate();
    }

    @Override
    public List<CheckRun> findInCompetition(@NonNull Integer competitionId) {
        List<?> rows = entityManager.createNativeQuery(RUNS + " WHERE k.competition_id = :competitionId ORDER BY r.check_id, r.competitor_id")
            .setParameter("competitionId", competitionId)
            .getResultList();
        return rows.stream().map(row -> run((Object[]) row)).toList();
    }

    private static CheckRun run(Object[] row) {
        return CheckRun.builder()
            .checkId(integer(row[0]))
            .criterionId(integer(row[1]))
            .competitorId(integer(row[2]))
            .agentId(integer(row[3]))
            .runId(uuid(row[4]))
            .outcome(Outcome.of(text(row[5])))
            .points(decimal(row[6]))
            .stdout(text(row[7]))
            .stderr(text(row[8]))
            .startedAt(instant(row[9]))
            .receivedAt(instant(row[10]))
            .durationMs(integer(row[11]))
            .build();
    }
}
