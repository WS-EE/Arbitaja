package com.arbitaja.backend.scoring.core.port.in.agent;

import com.arbitaja.backend.scoring.core.domain.model.check.AgentAssignment;
import lombok.NonNull;

/**
 * What an agent runs (spec 0023): the competition's times and state, its checks with their scripts, and per
 * competitor the filled-in addresses and expected outputs. No names or emails.
 */
public interface GetAgentAssignmentUseCase {

    AgentAssignment assignment(@NonNull AgentRequest request);
}
