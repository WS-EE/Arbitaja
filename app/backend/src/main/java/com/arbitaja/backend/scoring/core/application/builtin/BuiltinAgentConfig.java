package com.arbitaja.backend.scoring.core.application.builtin;

import com.arbitaja.backend.scoring.core.domain.model.builtin.BuiltinAgentProperties;
import com.arbitaja.backend.scoring.core.domain.model.builtin.BuiltinLogin;
import com.arbitaja.backend.scoring.core.domain.model.builtin.HostKeyChecking;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentFilesPort;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentRepositoryPort.CompetitionSettings;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Renders the built-in agent's {@code config.json} from the database (spec 0042): the fixed paths of the
 * container, the server's settings, and a section per competition that the agent applies only in that
 * competition's runner. Secrets appear only as the paths of their files.
 */
final class BuiltinAgentConfig {

    private BuiltinAgentConfig() {
    }

    /**
     * @param competitions the live competitions with a built-in agent, by id
     * @param settings     each competition's own settings (absent: none)
     * @param logins       every login, the server's and every competition's
     */
    static Map<String, Object> render(BuiltinAgentProperties properties, BuiltinAgentFilesPort files,
                                      HostKeyChecking serverHostKeyChecking, Collection<Integer> competitions,
                                      Function<Integer, CompetitionSettings> settings, List<BuiltinLogin> logins) {
        Map<String, Object> config = new LinkedHashMap<>();
        config.put("server_url", properties.serverUrl());
        // Only on the Compose network, where the stack's nginx answers plain http (decisions/0037.*).
        config.put("allow_plain_http", properties.serverUrl().startsWith("http://"));
        config.put("host_key_checking", serverHostKeyChecking.value());
        if (properties.localUser() != null && !properties.localUser().isBlank()) {
            config.put("local_user", properties.localUser());
        }
        if (properties.tempDir() != null && !properties.tempDir().isBlank()) {
            config.put("temp_dir", properties.tempDir());
        }
        config.put("known_hosts_dir", files.agentPath(BuiltinAgentFilesPort.Area.STATE, ""));
        config.put("trusted_hosts_dir", files.agentPath(BuiltinAgentFilesPort.Area.TRUSTED, ""));
        config.put("forget_dir", files.agentPath(BuiltinAgentFilesPort.Area.FORGET, ""));
        config.put("ssh", ssh(files, logins.stream().filter(l -> l.getCompetitionId() == null).toList()));
        Map<String, Object> sections = new LinkedHashMap<>();
        for (Integer id : competitions.stream().sorted().toList()) {
            CompetitionSettings own = settings.apply(id);
            Map<String, Object> section = new LinkedHashMap<>();
            section.put("use_server_logins", own.useServerLogins());
            if (own.hostKeyChecking() != null) {
                section.put("host_key_checking", own.hostKeyChecking().value());
            }
            section.put("ssh", ssh(files, logins.stream().filter(l -> id.equals(l.getCompetitionId())).toList()));
            sections.put(String.valueOf(id), section);
        }
        config.put("competitions", sections);
        return config;
    }

    /** One scope's logins as the agent's "ssh" object: default, default_jump, and hosts by name. */
    private static Map<String, Object> ssh(BuiltinAgentFilesPort files, List<BuiltinLogin> logins) {
        Map<String, Object> ssh = new LinkedHashMap<>();
        Map<String, Map<String, Object>> hosts = new LinkedHashMap<>();
        for (BuiltinLogin login : logins) {
            Map<String, Object> rendered = login(files, login);
            if (login.getTargetHostId() == null) {
                ssh.put(login.isJump() ? "default_jump" : "default", rendered);
                continue;
            }
            Map<String, Object> host = hosts.computeIfAbsent(login.getTargetHostName(), name -> new LinkedHashMap<>());
            if (login.isJump()) {
                host.put("jump", rendered);
            } else {
                rendered.forEach(host::putIfAbsent);
            }
        }
        if (!hosts.isEmpty()) {
            ssh.put("hosts", hosts);
        }
        return ssh;
    }

    private static Map<String, Object> login(BuiltinAgentFilesPort files, BuiltinLogin login) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (login.getUser() != null && !login.getUser().isBlank()) {
            out.put("user", login.getUser());
        }
        if (login.getPort() != null) {
            out.put("port", login.getPort());
        }
        if (login.hasKey()) {
            out.put("identity_files", List.of(files.agentPath(BuiltinAgentFilesPort.Area.SECRETS, login.getKeyFile())));
        }
        if (login.hasPassword()) {
            out.put("password_file", files.agentPath(BuiltinAgentFilesPort.Area.SECRETS, login.getPasswordFile()));
        }
        return out;
    }
}
