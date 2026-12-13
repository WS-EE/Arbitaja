package com.arbitaja.backend.scoring.core.domain.model.check;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import lombok.Builder;
import lombok.Getter;

/**
 * One automatic test of one criterion in one competition (spec 0023): a script, the target host it runs
 * against and how it gets there, and the match rule. It runs once per competitor in every round.
 */
@Getter
@Builder(toBuilder = true)
public class ScoringCheck {

    public static final int DEFAULT_TIMEOUT_SECONDS = 30;
    public static final int MAX_TIMEOUT_SECONDS = 300;

    private Integer id;
    private Integer competitionId;
    private Integer criterionId;
    /** How the agent is picked for each competitor; {@link #agentId} is set only for {@link AgentMode#AGENT}. */
    @Builder.Default
    private AgentMode agentMode = AgentMode.COMPETITOR_DEFAULT;
    /** The agent that runs it for every competitor, under {@link AgentMode#AGENT}; null otherwise. */
    private Integer agentId;
    private Integer scriptId;
    /** The target host; required for ssh, optional for local (the script then gets no target address). */
    private Integer targetHostId;
    private Transport transport;
    private MatchRule matchRule;
    private String expectedOutput;
    private int timeoutSeconds;
    private String args;

    public void validate() {
        if (timeoutSeconds < 1 || timeoutSeconds > MAX_TIMEOUT_SECONDS) {
            throw new ValidationException("timeout_seconds: must be between 1 and " + MAX_TIMEOUT_SECONDS);
        }
        if (agentMode == AgentMode.AGENT && agentId == null) {
            throw new ValidationException("agent_id: is required when agent_mode is agent");
        }
        if (agentMode != AgentMode.AGENT && agentId != null) {
            throw new ValidationException("agent_id: only with agent_mode agent");
        }
        if (transport == Transport.SSH && targetHostId == null) {
            throw new ValidationException("target_host_id: is required for ssh checks");
        }
        matchRule.validate(expectedOutput);
        if (args != null && args.length() > 4096) {
            throw new ValidationException("args: at most 4096 characters");
        }
    }

    /**
     * Whether the agent with this id runs the check for a competitor, by {@link #agentMode}: the check's own
     * agent, the competition's default agent, or the competitor's default agent falling back to the
     * competition's. The only place that decides it (decisions/0032.*).
     */
    public boolean runBy(Integer agent, Integer competitorAgentId, Integer defaultAgentId) {
        Integer runner = switch (agentMode) {
            case AGENT -> agentId;
            case COMPETITION_DEFAULT -> defaultAgentId;
            case COMPETITOR_DEFAULT -> competitorAgentId != null ? competitorAgentId : defaultAgentId;
        };
        return runner != null && runner.equals(agent);
    }
}
