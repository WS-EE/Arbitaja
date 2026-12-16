package com.arbitaja.backend.scoring.core.application.builtin;

import com.arbitaja.backend.scoring.core.domain.model.builtin.BuiltinAgentProperties;
import com.arbitaja.backend.scoring.core.domain.model.builtin.BuiltinLogin;
import com.arbitaja.backend.scoring.core.domain.model.builtin.HostKeyChecking;
import com.arbitaja.backend.scoring.core.port.out.builtin.BuiltinAgentRepositoryPort.CompetitionSettings;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class BuiltinAgentConfigTest {

    private static final BuiltinAgentProperties PROPERTIES =
        new BuiltinAgentProperties(true, "http://frontend:8080/api/", "scripts", "/tmp", 14);

    @Test
    @SuppressWarnings("unchecked")
    void rendersServerAndCompetitionSectionsWithSecretPathsOnly() {
        List<BuiltinLogin> logins = List.of(
            BuiltinLogin.builder().id(1).user("srv").keyFile("server-key-1").keyFingerprint("SHA256:x").build(),
            BuiltinLogin.builder().id(2).competitionId(5).user("comp").port(2222).build(),
            BuiltinLogin.builder().id(3).competitionId(5).targetHostId(9).targetHostName("web").user("root")
                .passwordFile("c5-password-1").build(),
            BuiltinLogin.builder().id(4).competitionId(5).targetHostId(9).targetHostName("web").jump(true).user("jumper").build(),
            BuiltinLogin.builder().id(5).competitionId(6).user("other").build());

        Map<String, Object> config = BuiltinAgentConfig.render(PROPERTIES, new MemoryFiles(), HostKeyChecking.ACCEPT_NEW,
            List.of(5), id -> new CompetitionSettings(true, HostKeyChecking.STRICT), logins);

        assertEquals("http://frontend:8080/api/", config.get("server_url"));
        assertEquals(true, config.get("allow_plain_http"));
        assertEquals("accept-new", config.get("host_key_checking"));
        assertEquals("/run/arbitaja-agent/state", config.get("known_hosts_dir"));
        Map<String, Object> ssh = (Map<String, Object>) config.get("ssh");
        assertEquals(Map.of("user", "srv", "identity_files", List.of("/run/arbitaja-agent/config/secrets/server-key-1")),
            ssh.get("default"));

        Map<String, Object> competitions = (Map<String, Object>) config.get("competitions");
        assertEquals(List.of("5"), List.copyOf(competitions.keySet()), "only competitions the agent serves");
        Map<String, Object> five = (Map<String, Object>) competitions.get("5");
        assertEquals(true, five.get("use_server_logins"));
        assertEquals("strict", five.get("host_key_checking"));
        Map<String, Object> fiveSsh = (Map<String, Object>) five.get("ssh");
        assertEquals(Map.of("user", "comp", "port", 2222), fiveSsh.get("default"));
        Map<String, Object> web = (Map<String, Object>) ((Map<String, Object>) fiveSsh.get("hosts")).get("web");
        assertEquals("root", web.get("user"));
        assertEquals("/run/arbitaja-agent/config/secrets/c5-password-1", web.get("password_file"));
        assertEquals(Map.of("user", "jumper"), web.get("jump"));
        assertFalse(config.toString().contains("SHA256"), "fingerprints aren't the agent's business");
    }
}
