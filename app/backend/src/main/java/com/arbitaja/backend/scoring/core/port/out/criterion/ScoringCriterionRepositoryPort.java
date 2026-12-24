package com.arbitaja.backend.scoring.core.port.out.criterion;

import com.arbitaja.backend.scoring.core.domain.model.ScoringCriterion;
import lombok.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Output port for persistence operations on scoring criteria.
 */
public interface ScoringCriterionRepositoryPort {

    List<ScoringCriterion> findAll();

    Optional<ScoringCriterion> findById(@NonNull Integer id);

    ScoringCriterion save(@NonNull ScoringCriterion criterion);

    /**
     * @return true if any scoring history entry references the criterion
     */
    boolean hasScoringHistory(@NonNull Integer id);

    /**
     * @return how many scoring checks (spec 0023), in any competition, test the criterion
     */
    long countChecks(@NonNull Integer id);

    /**
     * Deletes the criterion and its links to competitions.
     */
    void deleteById(@NonNull Integer id);

    Page<ScoringCriterion> findPaged(String search, Pageable pageable);

    /**
     * The highest score that can count in any competition, including older and deleted scores.
     * A correction permanently replaces its predecessor, even after a restore.
     */
    Optional<RecordedScore> findHighestRecoverableScore(@NonNull Integer criterionId);

    record RecordedScore(double points, String competitionName) {
    }

    /** Archived and deleted competitions that link the criterion, deleted ones first (spec 0024). */
    List<FrozenCompetition> findArchivedOrDeletedCompetitionsLinking(@NonNull Integer criterionId);

    record FrozenCompetition(String name, Instant deletedAt) {

        public boolean isDeleted() {
            return deletedAt != null;
        }
    }
}
