package com.arbitaja.backend.scoring.core.domain.model;

import com.arbitaja.backend.scoring.core.domain.exception.ValidationException;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Core domain model for a scoring criterion definition.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class ScoringCriterion {

    private Integer id;
    private String name;
    private String description;
    private Boolean manual;
    private Double totalPoints;
    private String expectedResult;
    private Integer visibilityLevel;

    /**
     * The points rule every way of recording shares (the API key path, the Add score form, corrections,
     * Set points): 0 up to {@code total_points}. Negative points are refused even without a total, with the
     * messages {@code docs/app/add_history.md} documents.
     */
    public void checkPoints(double points) {
        if (totalPoints != null && (points < 0 || points > totalPoints)) {
            throw ValidationException.pointsOutOfRange(totalPoints);
        }
        if (points < 0) {
            throw ValidationException.negativePoints();
        }
    }

    public boolean isManualOnly() {
        return Boolean.TRUE.equals(manual);
    }
}
