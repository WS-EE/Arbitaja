package com.arbitaja.backend.scoring.core.application.agent;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringAgent;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The Server Built-in Agent is the default only when someone made it so (decisions/0038.*). */
class DefaultAgentTest {

    @Test
    void theBuiltinAgentIsNeverTheDefaultByFallingBack() {
        ScoringAgent builtin = agent(1, true, false);
        assertNull(AgentRequests.defaultAgentOf(List.of(builtin)));
        assertEquals(2, AgentRequests.defaultAgentOf(List.of(builtin, agent(2, false, false))));
    }

    @Test
    void theBuiltinAgentIsTheDefaultWhenMadeSo() {
        assertEquals(1, AgentRequests.defaultAgentOf(List.of(agent(1, true, true), agent(2, false, false))));
    }

    @Test
    void theBuiltinAgentHasNoAllowedAddresses() {
        ScoringAgent builtin = ScoringAgent.builder().competitionId(5).name(ScoringAgent.BUILTIN_NAME).builtin(true)
            .enabled(true).allowedAddresses(List.of("10.0.0.0/8")).roundIntervalSeconds(60).concurrency(4).build();
        assertThrows(ValidationException.class, builtin::validate);
    }

    private static ScoringAgent agent(int id, boolean builtin, boolean isDefault) {
        return ScoringAgent.builder().id(id).competitionId(5).name(builtin ? ScoringAgent.BUILTIN_NAME : "agent" + id)
            .builtin(builtin).defaultAgent(isDefault).enabled(true).allowedAddresses(List.of())
            .roundIntervalSeconds(60).concurrency(4).build();
    }
}
