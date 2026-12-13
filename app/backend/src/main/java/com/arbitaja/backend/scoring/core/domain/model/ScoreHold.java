package com.arbitaja.backend.scoring.core.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * A person's points for one competitor and one checked criterion (spec 0023). While it is open
 * (not released), the agent's outcomes there record nothing.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ScoreHold {

    private Integer id;
    private Integer competitionId;
    private Integer competitorId;
    private Integer criterionId;
    private Integer heldByUserId;
    private String heldByUsername;
    private Instant heldAt;
    private Integer releasedByUserId;
    private Instant releasedAt;

    public boolean isOpen() {
        return releasedAt == null;
    }
}
