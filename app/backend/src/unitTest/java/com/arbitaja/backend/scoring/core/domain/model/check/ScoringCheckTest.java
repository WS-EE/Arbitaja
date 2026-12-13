package com.arbitaja.backend.scoring.core.domain.model.check;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScoringCheckTest {

    private static ScoringCheck check(AgentMode mode, Integer agentId, Integer targetHostId, Transport transport) {
        return ScoringCheck.builder().id(5).criterionId(9).scriptId(2).agentMode(mode).agentId(agentId)
            .targetHostId(targetHostId).transport(transport).matchRule(MatchRule.EXIT_CODE).timeoutSeconds(30).build();
    }

    private static ScoringCheck check(AgentMode mode, Integer agentId) {
        return check(mode, agentId, 1, Transport.SSH);
    }

    @Test
    void aSpecificAgentRunsItForEveryCompetitor() {
        ScoringCheck check = check(AgentMode.AGENT, 3);
        assertTrue(check.runBy(3, 7, 1));
        assertFalse(check.runBy(7, 7, 1));
        assertFalse(check.runBy(1, null, 1));
    }

    @Test
    void theCompetitionDefaultIgnoresTheCompetitorsAgent() {
        ScoringCheck check = check(AgentMode.COMPETITION_DEFAULT, null);
        assertTrue(check.runBy(1, 7, 1));
        assertFalse(check.runBy(7, 7, 1));
    }

    @Test
    void theCompetitorsDefaultFallsBackToTheCompetitionDefault() {
        ScoringCheck check = check(AgentMode.COMPETITOR_DEFAULT, null);
        assertTrue(check.runBy(7, 7, 1));
        assertFalse(check.runBy(1, 7, 1));
        assertTrue(check.runBy(1, null, 1));
        assertFalse(check.runBy(7, null, 1));
    }

    @Test
    void withoutAnyAgentNobodyRunsIt() {
        assertFalse(check(AgentMode.COMPETITOR_DEFAULT, null).runBy(1, null, null));
    }

    @Test
    void anAgentIsGivenExactlyForTheAgentMode() {
        assertEquals("agent_id: is required when agent_mode is agent",
            assertThrows(ValidationException.class, () -> check(AgentMode.AGENT, null).validate()).getMessage());
        assertEquals("agent_id: only with agent_mode agent",
            assertThrows(ValidationException.class, () -> check(AgentMode.COMPETITION_DEFAULT, 3).validate()).getMessage());
    }

    @Test
    void onlySshChecksNeedATargetHost() {
        var refused = assertThrows(ValidationException.class,
            () -> check(AgentMode.COMPETITOR_DEFAULT, null, null, Transport.SSH).validate());
        assertEquals("target_host_id: is required for ssh checks", refused.getMessage());
        assertDoesNotThrow(() -> check(AgentMode.COMPETITOR_DEFAULT, null, null, Transport.LOCAL).validate());
    }
}
