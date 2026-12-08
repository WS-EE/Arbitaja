package com.arbitaja.backend.scoring.core.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Latest score for a single criterion.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "criterionId")
public class CriterionResult {

    private Integer criterionId;
    private String criterionName;
    private Double points;
    /** The criterion's maximum points; {@code null} if the criterion has none. */
    private Double totalPoints;
    /**
     * Who recorded the current score; {@code null} if nobody has, the row predates personal
     * API keys, or the viewer may not see it (only viewers with VIEW_UNPUBLISHED_RESULTS do).
     */
    private String recordedBy;
}
