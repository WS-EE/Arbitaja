package com.arbitaja.backend.scoring.core.domain.model.check;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;

/** How a check picks the agent that runs it for each competitor (spec 0030, decisions/0032.*). */
public enum AgentMode {
    /** The competition's default agent, for every competitor. */
    COMPETITION_DEFAULT("competition_default"),
    /** The competitor's default agent, else the competition's default agent. */
    COMPETITOR_DEFAULT("competitor_default"),
    /** The check's own agent, for every competitor. */
    AGENT("agent");

    private final String value;

    AgentMode(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static AgentMode of(String value) {
        for (AgentMode mode : values()) {
            if (mode.value.equals(value)) {
                return mode;
            }
        }
        throw new ValidationException("agent_mode: must be competition_default, competitor_default or agent");
    }
}
