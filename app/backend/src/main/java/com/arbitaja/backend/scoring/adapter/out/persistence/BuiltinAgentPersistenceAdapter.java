package com.arbitaja.backend.scoring.adapter.out.persistence;

import com.arbitaja.backend.scoring.core.domain.model.builtin.BuiltinLogin;
import com.arbitaja.backend.scoring.core.domain.model.builtin.HostKeyChecking;
import com.arbitaja.backend.scoring.core.domain.model.builtin.SecretKind;
import com.arbitaja.backend.scoring.core.domain.model.builtin.SshHostKey;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentRepositoryPort;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import static com.arbitaja.backend.common.persistence.NativeValues.bool;
import static com.arbitaja.backend.common.persistence.NativeValues.instant;
import static com.arbitaja.backend.common.persistence.NativeValues.integer;
import static com.arbitaja.backend.common.persistence.NativeValues.text;

/**
 * The Server Built-in Agent's settings in native SQL (spec 0042). Only this adapter writes its tables; the
 * usernames of who set what come from {@code "user"} without foreign keys, as in the audit.
 */
@Component
@RequiredArgsConstructor
public class BuiltinAgentPersistenceAdapter implements BuiltinAgentRepositoryPort {

    private static final String LOGINS = """
        SELECT l.id, l.competition_id, l.target_host_id, h.name, l.jump, l.ssh_user, l.port,
               l.key_file, l.key_fingerprint, l.key_set_at, ku.username,
               l.password_file, l.password_set_at, pu.username
        FROM builtin_agent_login l
        LEFT JOIN scoring_host h ON h.id = l.target_host_id
        LEFT JOIN "user" ku ON ku.id = l.key_set_by_user_id
        LEFT JOIN "user" pu ON pu.id = l.password_set_by_user_id
        """;
    private static final String TRUSTED = """
        SELECT k.id, k.competition_id, k.host_name, k.key_type, k.key_data, k.fingerprint, k.added_at, u.username
        FROM builtin_agent_host_key k LEFT JOIN "user" u ON u.id = k.added_by_user_id
        """;
    private static final String AGENTS = """
        SELECT a.id, a.competition_id, c.name, a.user_id, a.enabled, a.is_default, a.last_seen_at, a.agent_version,
               c.end_time, (c.archived_at IS NULL AND c.deleted_at IS NULL)
        FROM scoring_agent a JOIN competition c ON c.id = a.competition_id
        WHERE a.builtin
        """;

    private final EntityManager entityManager;

    @Override
    public ServerSettings findServerSettings() {
        return first("""
                SELECT s.host_key_checking, s.updated_at, u.username
                FROM builtin_agent_settings s LEFT JOIN "user" u ON u.id = s.updated_by_user_id WHERE s.id = 1""",
            Map.of(), row -> new ServerSettings(HostKeyChecking.of(text(row[0])), instant(row[1]), text(row[2])))
            .orElse(new ServerSettings(HostKeyChecking.ACCEPT_NEW, null, null));
    }

    @Override
    public void saveServerSettings(@NonNull HostKeyChecking hostKeyChecking, @NonNull Instant at, Integer userId) {
        entityManager.createNativeQuery("""
                INSERT INTO builtin_agent_settings (id, host_key_checking, updated_at, updated_by_user_id)
                VALUES (1, :mode, :at, CAST(:userId AS integer))
                ON CONFLICT (id) DO UPDATE SET host_key_checking = :mode, updated_at = :at,
                                               updated_by_user_id = CAST(:userId AS integer)""")
            .setParameter("mode", hostKeyChecking.value())
            .setParameter("at", Timestamp.from(at))
            .setParameter("userId", userId)
            .executeUpdate();
    }

    @Override
    public CompetitionSettings findCompetitionSettings(@NonNull Integer competitionId) {
        return first("SELECT use_server_logins, host_key_checking FROM builtin_agent_competition WHERE competition_id = :id",
            Map.of("id", competitionId), row -> new CompetitionSettings(bool(row[0]), HostKeyChecking.of(text(row[1]))))
            .orElse(CompetitionSettings.NONE);
    }

    @Override
    public void saveHostKeyChecking(@NonNull Integer competitionId, HostKeyChecking hostKeyChecking) {
        entityManager.createNativeQuery("""
                INSERT INTO builtin_agent_competition (competition_id, host_key_checking) VALUES (:id, CAST(:mode AS varchar))
                ON CONFLICT (competition_id) DO UPDATE SET host_key_checking = CAST(:mode AS varchar)""")
            .setParameter("id", competitionId)
            .setParameter("mode", hostKeyChecking == null ? null : hostKeyChecking.value())
            .executeUpdate();
    }

    @Override
    public void saveUseServerLogins(@NonNull Integer competitionId, boolean useServerLogins) {
        entityManager.createNativeQuery("""
                INSERT INTO builtin_agent_competition (competition_id, use_server_logins) VALUES (:id, :use)
                ON CONFLICT (competition_id) DO UPDATE SET use_server_logins = :use""")
            .setParameter("id", competitionId)
            .setParameter("use", useServerLogins)
            .executeUpdate();
    }

    @Override
    public List<CompetitionChoice> findCompetitionChoices() {
        return list("""
                SELECT c.id, c.name, c.archived_at IS NOT NULL, COALESCE(b.use_server_logins, false)
                FROM competition c LEFT JOIN builtin_agent_competition b ON b.competition_id = c.id
                WHERE c.deleted_at IS NULL ORDER BY c.start_time DESC, c.id DESC""",
            Map.of(), row -> new CompetitionChoice(integer(row[0]), text(row[1]), bool(row[2]), bool(row[3])));
    }

    @Override
    public Set<Integer> findCompetitionsUsingServerLogins() {
        return new HashSet<>(list("""
                SELECT b.competition_id FROM builtin_agent_competition b JOIN competition c ON c.id = b.competition_id
                WHERE b.use_server_logins AND c.deleted_at IS NULL""",
            Map.of(), row -> integer(row[0])));
    }

    @Override
    public List<BuiltinLogin> findLogins(Integer competitionId) {
        if (competitionId == null) {
            return list(LOGINS + "WHERE l.competition_id IS NULL ORDER BY l.jump", Map.of(), BuiltinAgentPersistenceAdapter::login);
        }
        return list(LOGINS + "WHERE l.competition_id = :id ORDER BY l.target_host_id NULLS FIRST, l.jump",
            Map.of("id", competitionId), BuiltinAgentPersistenceAdapter::login);
    }

    @Override
    public List<BuiltinLogin> findAllLogins() {
        return list(LOGINS + "ORDER BY l.competition_id NULLS FIRST, l.target_host_id NULLS FIRST, l.jump", Map.of(),
            BuiltinAgentPersistenceAdapter::login);
    }

    @Override
    public Optional<BuiltinLogin> findLogin(Integer competitionId, Integer targetHostId, boolean jump) {
        Map<String, Object> parameters = new LinkedHashMap<>();
        parameters.put("competitionId", competitionId);
        parameters.put("hostId", targetHostId);
        parameters.put("jump", jump);
        return first(LOGINS + """
                WHERE l.competition_id IS NOT DISTINCT FROM CAST(:competitionId AS integer)
                  AND l.target_host_id IS NOT DISTINCT FROM CAST(:hostId AS integer) AND l.jump = :jump""",
            parameters, BuiltinAgentPersistenceAdapter::login);
    }

    @Override
    public BuiltinLogin saveLogin(Integer competitionId, Integer targetHostId, boolean jump, String user, Integer port) {
        Query query = entityManager.createNativeQuery("""
                INSERT INTO builtin_agent_login (competition_id, target_host_id, jump, ssh_user, port)
                VALUES (CAST(:competitionId AS integer), CAST(:hostId AS integer), :jump, CAST(:user AS varchar),
                        CAST(:port AS integer))
                ON CONFLICT ON CONSTRAINT builtin_agent_login_one
                DO UPDATE SET ssh_user = CAST(:user AS varchar), port = CAST(:port AS integer)""");
        query.setParameter("competitionId", competitionId)
            .setParameter("hostId", targetHostId)
            .setParameter("jump", jump)
            .setParameter("user", user)
            .setParameter("port", port)
            .executeUpdate();
        return findLogin(competitionId, targetHostId, jump).orElseThrow();
    }

    @Override
    public void saveSecret(@NonNull Integer loginId, @NonNull SecretKind kind, String fileName, String fingerprint,
                           Instant at, Integer userId) {
        String sql = kind == SecretKind.PRIVATE_KEY
            ? """
              UPDATE builtin_agent_login SET key_file = CAST(:file AS varchar), key_fingerprint = CAST(:fingerprint AS varchar),
                     key_set_at = CAST(:at AS timestamptz), key_set_by_user_id = CAST(:userId AS integer) WHERE id = :id"""
            : """
              UPDATE builtin_agent_login SET password_file = CAST(:file AS varchar), password_set_at = CAST(:at AS timestamptz),
                     password_set_by_user_id = CAST(:userId AS integer) WHERE id = :id""";
        Query query = entityManager.createNativeQuery(sql)
            .setParameter("id", loginId)
            .setParameter("file", fileName)
            .setParameter("at", at == null ? null : Timestamp.from(at))
            .setParameter("userId", userId);
        if (kind == SecretKind.PRIVATE_KEY) {
            query.setParameter("fingerprint", fingerprint);
        }
        query.executeUpdate();
    }

    @Override
    public void deleteLogin(@NonNull Integer loginId) {
        entityManager.createNativeQuery("DELETE FROM builtin_agent_login WHERE id = :id").setParameter("id", loginId)
            .executeUpdate();
    }

    @Override
    public Set<String> findSecretFiles() {
        return new HashSet<>(list("""
                SELECT key_file FROM builtin_agent_login WHERE key_file IS NOT NULL
                UNION SELECT password_file FROM builtin_agent_login WHERE password_file IS NOT NULL""",
            Map.of(), row -> text(row[0])));
    }

    @Override
    public List<TrustedKey> findTrustedKeys(Integer competitionId) {
        return list(TRUSTED + "WHERE k.competition_id = :id ORDER BY k.host_name, k.id", Map.of("id", competitionId),
            BuiltinAgentPersistenceAdapter::trusted);
    }

    @Override
    public List<TrustedKey> findAllTrustedKeys() {
        return list(TRUSTED + "ORDER BY k.competition_id, k.host_name, k.id", Map.of(), BuiltinAgentPersistenceAdapter::trusted);
    }

    @Override
    public TrustedKey addTrustedKey(@NonNull Integer competitionId, @NonNull SshHostKey key, @NonNull Instant at,
                                    Integer userId) {
        Integer id = integer(entityManager.createNativeQuery("""
                INSERT INTO builtin_agent_host_key (competition_id, host_name, key_type, key_data, fingerprint, added_at,
                                                    added_by_user_id)
                VALUES (:competitionId, :host, :type, :data, :fingerprint, :at, CAST(:userId AS integer)) RETURNING id""")
            .setParameter("competitionId", competitionId)
            .setParameter("host", key.hostName())
            .setParameter("type", key.keyType())
            .setParameter("data", key.keyData())
            .setParameter("fingerprint", key.fingerprint())
            .setParameter("at", Timestamp.from(at))
            .setParameter("userId", userId)
            .getSingleResult());
        return first(TRUSTED + "WHERE k.id = :id", Map.of("id", id), BuiltinAgentPersistenceAdapter::trusted).orElseThrow();
    }

    @Override
    public void deleteTrustedKey(@NonNull Integer id) {
        entityManager.createNativeQuery("DELETE FROM builtin_agent_host_key WHERE id = :id").setParameter("id", id)
            .executeUpdate();
    }

    @Override
    public List<ForgottenKey> findForgottenKeys(Integer competitionId) {
        return list("""
                SELECT competition_id, host_name, fingerprint, forgotten_at FROM builtin_agent_forgotten_key
                WHERE competition_id = :id ORDER BY id""", Map.of("id", competitionId),
            row -> new ForgottenKey(integer(row[0]), text(row[1]), text(row[2]), instant(row[3])));
    }

    @Override
    public List<ForgottenKey> findAllForgottenKeys() {
        return list("SELECT competition_id, host_name, fingerprint, forgotten_at FROM builtin_agent_forgotten_key ORDER BY id", Map.of(),
            row -> new ForgottenKey(integer(row[0]), text(row[1]), text(row[2]), instant(row[3])));
    }

    @Override
    public void addForgottenKey(@NonNull Integer competitionId, @NonNull String hostName, @NonNull String fingerprint,
                                @NonNull Instant at, Integer userId) {
        entityManager.createNativeQuery("""
                INSERT INTO builtin_agent_forgotten_key (competition_id, host_name, fingerprint, forgotten_at,
                                                         forgotten_by_user_id)
                VALUES (:competitionId, :host, :fingerprint, :at, CAST(:userId AS integer))
                ON CONFLICT ON CONSTRAINT builtin_agent_forgotten_key_one
                DO UPDATE SET forgotten_at = GREATEST(EXCLUDED.forgotten_at,
                    builtin_agent_forgotten_key.forgotten_at + INTERVAL '1 microsecond'),
                    forgotten_by_user_id = EXCLUDED.forgotten_by_user_id""")
            .setParameter("competitionId", competitionId)
            .setParameter("host", hostName)
            .setParameter("fingerprint", fingerprint)
            .setParameter("at", Timestamp.from(at))
            .setParameter("userId", userId)
            .executeUpdate();
    }

    @Override
    public void deleteForgottenKey(@NonNull ForgottenKey request) {
        entityManager.createNativeQuery("""
                DELETE FROM builtin_agent_forgotten_key
                WHERE competition_id = :competitionId AND host_name = :host
                  AND fingerprint = :fingerprint AND forgotten_at = :at""")
            .setParameter("competitionId", request.competitionId())
            .setParameter("host", request.hostName())
            .setParameter("fingerprint", request.fingerprint())
            .setParameter("at", Timestamp.from(request.forgottenAt()))
            .executeUpdate();
    }

    @Override
    public List<BuiltinAgentRef> findBuiltinAgents() {
        return list(AGENTS + "ORDER BY a.competition_id", Map.of(), BuiltinAgentPersistenceAdapter::agent);
    }

    @Override
    public Optional<BuiltinAgentRef> findBuiltinAgent(@NonNull Integer competitionId) {
        return first(AGENTS + "AND a.competition_id = :id", Map.of("id", competitionId), BuiltinAgentPersistenceAdapter::agent);
    }

    @Override
    public List<Integer> findLiveCompetitionsWithoutBuiltin() {
        return list("""
                SELECT c.id FROM competition c
                WHERE c.archived_at IS NULL AND c.deleted_at IS NULL
                  AND NOT EXISTS (SELECT 1 FROM scoring_agent a WHERE a.competition_id = c.id AND a.builtin)
                ORDER BY c.id""", Map.of(), row -> integer(row[0]));
    }

    // Mapping

    private static BuiltinLogin login(Object[] row) {
        return BuiltinLogin.builder()
            .id(integer(row[0]))
            .competitionId(integer(row[1]))
            .targetHostId(integer(row[2]))
            .targetHostName(text(row[3]))
            .jump(bool(row[4]))
            .user(text(row[5]))
            .port(integer(row[6]))
            .keyFile(text(row[7]))
            .keyFingerprint(text(row[8]))
            .keySetAt(instant(row[9]))
            .keySetBy(text(row[10]))
            .passwordFile(text(row[11]))
            .passwordSetAt(instant(row[12]))
            .passwordSetBy(text(row[13]))
            .build();
    }

    private static TrustedKey trusted(Object[] row) {
        return new TrustedKey(integer(row[0]), integer(row[1]),
            new SshHostKey(text(row[2]), text(row[3]), text(row[4]), text(row[5])), instant(row[6]), text(row[7]));
    }

    private static BuiltinAgentRef agent(Object[] row) {
        return new BuiltinAgentRef(integer(row[0]), integer(row[1]), text(row[2]), integer(row[3]), bool(row[4]),
            bool(row[5]), instant(row[6]), text(row[7]), instant(row[8]), bool(row[9]));
    }

    // Helpers

    private <T> List<T> list(String sql, Map<String, Object> parameters, Function<Object[], T> mapper) {
        Query query = entityManager.createNativeQuery(sql);
        parameters.forEach(query::setParameter);
        return ((List<?>) query.getResultList()).stream()
            .map(row -> mapper.apply(row instanceof Object[] array ? array : new Object[]{row}))
            .toList();
    }

    private <T> Optional<T> first(String sql, Map<String, Object> parameters, Function<Object[], T> mapper) {
        return list(sql, parameters, mapper).stream().findFirst();
    }
}
