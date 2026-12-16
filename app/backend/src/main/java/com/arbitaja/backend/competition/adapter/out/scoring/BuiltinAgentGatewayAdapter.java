package com.arbitaja.backend.competition.adapter.out.scoring;

import com.arbitaja.backend.competition.core.port.out.scoring.BuiltinAgentGatewayPort;
import com.arbitaja.backend.scoring.core.port.in.builtin.MaintainBuiltinAgentUseCase;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Calls the scoring module's built-in agent in-port (spec 0042); scoring must not depend on this module. */
@Component
@RequiredArgsConstructor
public class BuiltinAgentGatewayAdapter implements BuiltinAgentGatewayPort {

    private final MaintainBuiltinAgentUseCase builtinAgent;

    @Override
    public void ensureFor(@NonNull Integer competitionId) {
        builtinAgent.ensureFor(competitionId);
    }
}
