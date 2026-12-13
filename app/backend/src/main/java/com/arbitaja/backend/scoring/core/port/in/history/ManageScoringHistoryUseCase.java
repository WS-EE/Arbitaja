package com.arbitaja.backend.scoring.core.port.in.history;

import com.arbitaja.backend.scoring.core.domain.model.DeletedScores;
import com.arbitaja.backend.scoring.core.domain.model.HistoryFilter;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import lombok.NonNull;

import java.util.List;

/**
 * Input port for changing recorded scores (spec 0024): append-only corrections, deletes (one row or by
 * filter, always with whole correction chains and inside one competition) and restores. The endpoints check
 * the permission keys in the competition; the services check the competition's state.
 */
public interface ManageScoringHistoryUseCase {

    ScoringHistoryEntry correct(@NonNull Integer competitionId, @NonNull Integer scoreId, @NonNull Double points,
                                @NonNull String username);

    DeletedScores deleteOne(@NonNull Integer competitionId, @NonNull Integer scoreId, @NonNull String username);

    DeletedScores deleteMatching(@NonNull Integer competitionId, @NonNull HistoryFilter filter, long expectedCount,
                                 @NonNull String username);

    List<ScoringHistoryEntry> restore(@NonNull Integer competitionId, @NonNull List<Integer> ids, @NonNull String username);
}
