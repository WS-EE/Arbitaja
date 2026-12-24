package com.arbitaja.backend.scoring.core.port.out.history;

import com.arbitaja.backend.scoring.core.domain.model.HistoryFilter;
import com.arbitaja.backend.scoring.core.domain.model.ScoringHistoryEntry;
import lombok.NonNull;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Moves score rows between {@code scoring_history} and the archive table {@code scoring_history_deleted}
 * (spec 0024). Rows always move with their whole correction chain and keep their ids.
 */
public interface ScoringHistoryArchivePort {

    /**
     * Locks and returns the live rows that count (not replaced) and match the filter, so no correction
     * can join their chains while they are deleted.
     */
    List<Integer> lockMatchingRows(@NonNull Integer competitionId, @NonNull HistoryFilter filter);

    /** Locks the given live rows of the competition that aren't replaced, and returns their ids. */
    List<Integer> lockRows(@NonNull Integer competitionId, @NonNull Collection<Integer> ids);

    /** Check all unreplaced scores that a deletion or a restore can expose in an older database. */
    boolean exceedsMaximumAfterMove(@NonNull Collection<Integer> movedIds);

    /** Moves the rows and every row their chains replace into the archive, in one statement. */
    List<ScoringHistoryEntry> moveChainsToArchive(@NonNull Collection<Integer> chainHeadIds, @NonNull UUID batchId,
                                                  Integer deletedByUserId, @NonNull Instant deletedAt);

    /** Lock deleted rows of this competition among {@code ids}, including every row in their chains. */
    List<Integer> lockDeletedChains(@NonNull Integer competitionId, @NonNull Collection<Integer> ids);

    /** Puts deleted rows back with their original ids, times and chains. */
    List<ScoringHistoryEntry> restoreFromArchive(@NonNull Collection<Integer> ids);

    /** Records one delete or restore for the Score changes view, with the ids of the rows it moved. */
    void recordBatch(@NonNull UUID batchId, @NonNull Integer competitionId, @NonNull String kind,
                     Map<String, Object> filter, String reason, Integer userId, @NonNull Instant at,
                     @NonNull Collection<Integer> rowIds);
}
