package com.arbitaja.backend.scoring.core.domain.model.check;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CheckTargetsTest {

    private final TargetHost host = TargetHost.builder().id(1).name("web").address("10.0.0.10")
        .jumpAddress("jump-{{team}}.ws.ee").build();

    private static ScoringCheck check(MatchRule rule, String expected) {
        return ScoringCheck.builder().id(5).criterionId(9).scriptId(2).targetHostId(1).transport(Transport.SSH)
            .matchRule(rule).expectedOutput(expected).timeoutSeconds(30).build();
    }

    @Test
    void fillsAddressesExpectedOutputAndPattern() {
        var target = CheckTargets.fill(check(MatchRule.REGEX, "^team{{team}}$"), host,
            new CompetitorVariables(4, "Alice", Map.of("team", "7"), null)).orElseThrow();
        assertEquals(4, target.competitorId());
        assertEquals("10.0.0.10", target.targetAddress());
        assertEquals("jump-7.ws.ee", target.jumpAddress());
        assertEquals("^team7$", target.expectedOutput());
        assertEquals("^team7$", target.pattern());
    }

    @Test
    void exitCodeChecksSendNoExpectedOutput() {
        var target = CheckTargets.fill(check(MatchRule.EXIT_CODE, null), host,
            new CompetitorVariables(4, null, Map.of("team", "7"), null)).orElseThrow();
        assertNull(target.expectedOutput());
        assertNull(target.pattern());
    }

    @Test
    void aCompetitorWhoseVariablesCantFillItGetsNoTarget() {
        CompetitorVariables competitor = new CompetitorVariables(4, null, Map.of(), null);
        ScoringCheck check = check(MatchRule.CONTAINS, "{{domain}}");
        assertTrue(CheckTargets.fill(check, host, competitor).isEmpty());
        assertEquals(List.of("team", "domain"), CheckTargets.missing(check, host, competitor));
    }

    @Test
    void aLocalCheckWithoutTargetHostGetsNoAddress() {
        ScoringCheck check = check(MatchRule.CONTAINS, "team{{team}}").toBuilder()
            .targetHostId(null).transport(Transport.LOCAL).build();
        CompetitorVariables competitor = new CompetitorVariables(4, null, Map.of("team", "7"), null);
        var target = CheckTargets.fill(check, null, competitor).orElseThrow();
        assertNull(target.targetAddress());
        assertNull(target.jumpAddress());
        assertEquals("team7", target.expectedOutput());
        assertEquals(List.of(), CheckTargets.missing(check, null, competitor));
    }
}
