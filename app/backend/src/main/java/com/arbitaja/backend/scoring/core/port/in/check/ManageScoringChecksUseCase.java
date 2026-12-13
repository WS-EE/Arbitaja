package com.arbitaja.backend.scoring.core.port.in.check;

import com.arbitaja.backend.scoring.core.domain.model.check.CheckScript;
import com.arbitaja.backend.scoring.core.domain.model.check.CompetitorVariables;
import com.arbitaja.backend.scoring.core.domain.model.check.ScoringCheck;
import com.arbitaja.backend.scoring.core.domain.model.check.TargetHost;
import lombok.Builder;
import lombok.NonNull;

import java.util.List;
import java.util.Map;

/**
 * Setting up a competition's checks (spec 0023): target hosts, scripts, checks and competitor variables.
 * Every change is refused while the competition is archived, and audited.
 */
public interface ManageScoringChecksUseCase {

    @Builder
    record HostCommand(String name, String address, String jumpAddress) {
    }

    @Builder
    record ScriptCommand(String name, String interpreter, String body) {
    }

    @Builder
    /** {@code agentMode} null: {@code agent} when an agent is given, else {@code competitor_default}. */
    record CheckCommand(Integer criterionId, String agentMode, Integer agentId, Integer scriptId, Integer targetHostId,
                        String transport, String matchRule, String expectedOutput, Integer timeoutSeconds,
                        String args) {
    }

    /** The competitor's variables and the hosts and checks they can't fill. */
    record VariablesRow(CompetitorVariables variables, List<String> unfilled) {
    }

    List<TargetHost> listHosts(@NonNull Integer competitionId);

    TargetHost createHost(@NonNull Integer competitionId, @NonNull HostCommand command);

    TargetHost updateHost(@NonNull Integer competitionId, @NonNull Integer hostId, @NonNull HostCommand command);

    void deleteHost(@NonNull Integer competitionId, @NonNull Integer hostId);

    List<CheckScript> listScripts(@NonNull Integer competitionId);

    CheckScript createScript(@NonNull Integer competitionId, @NonNull ScriptCommand command);

    CheckScript updateScript(@NonNull Integer competitionId, @NonNull Integer scriptId, @NonNull ScriptCommand command);

    void deleteScript(@NonNull Integer competitionId, @NonNull Integer scriptId);

    List<ScoringCheck> listChecks(@NonNull Integer competitionId);

    ScoringCheck createCheck(@NonNull Integer competitionId, @NonNull CheckCommand command);

    ScoringCheck updateCheck(@NonNull Integer competitionId, @NonNull Integer checkId, @NonNull CheckCommand command);

    void deleteCheck(@NonNull Integer competitionId, @NonNull Integer checkId);

    List<VariablesRow> listVariables(@NonNull Integer competitionId);

    CompetitorVariables setVariables(@NonNull Integer competitionId, @NonNull Integer competitorId,
                                     Map<String, Object> variables);
}
