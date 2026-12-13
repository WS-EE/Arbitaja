package com.arbitaja.backend.scoring.core.domain.model;

import com.arbitaja.backend.scoring.core.domain.model.check.CheckRun;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

/**
 * Single recorded score for a competitor against a criterion. A correction (spec 0024) is a new
 * entry with the same score time and {@link #replacesId} pointing at the row it replaces.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
@EqualsAndHashCode(of = "id")
public class ScoringHistoryEntry {

    private Integer id;
    private Integer competitionId;
    private Integer competitorId;
    private Integer scoringCriterionId;
    private String scoringCriterionName;
    private Double pointsGiven;
    private Timestamp createdAt;
    /** Who recorded it; null for rows recorded before personal API keys. */
    private Integer addedByUserId;
    /** Username of {@link #addedByUserId}, filled by the read queries only. */
    private String addedByUsername;
    /** The row this correction replaces, or null (spec 0024). */
    private Integer replacesId;
    /** When the correction was made; null for rows that aren't corrections. */
    private Instant correctedAt;
    /** The check whose outcome recorded the row (spec 0023), or null. */
    private Integer scoringCheckId;
    /** The target host the check ran against (spec 0023), or null. */
    private Integer scoringHostId;
    /** What the check printed on standard output (spec 0023), or null. */
    private String result;

    /** What the check printed on standard error (spec 0035), or null. */
    private String resultStderr;

    /** The check run the row's output came from (spec 0035): an agent score, Set points or Release; else null. */
    private UUID checkRunId;

    /** When that run started (spec 0035), or null. */
    private Instant checkRunStartedAt;

    /** Why a person recorded or corrected the score (spec 0035), or null. */
    private String reason;

    /** Copies a check run's output and identity onto this row (spec 0035). */
    public ScoringHistoryEntry withRunOutput(CheckRun run) {
        this.result = CheckRun.cut(run.getStdout());
        this.resultStderr = CheckRun.cut(run.getStderr());
        this.checkRunId = run.getRunId();
        this.checkRunStartedAt = run.getStartedAt();
        return this;
    }
}
