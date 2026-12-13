package com.arbitaja.backend.competition.adapter.out.persistence;

import com.arbitaja.backend.competition.adapter.out.persistence.repository.CompetitionJpaRepository;
import com.arbitaja.backend.competition.core.domain.model.ScoresOutsideTimes;
import com.arbitaja.backend.competition.core.port.out.competition.CompetitionScoreTimesPort;
import lombok.NonNull;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

import static com.arbitaja.backend.common.persistence.NativeValues.instant;
import static com.arbitaja.backend.common.persistence.NativeValues.longValue;

/** Counts a competition's current scores outside given times with one query on {@code scoring_history}. */
@Component
@RequiredArgsConstructor
public class CompetitionScoreTimesPersistenceAdapter implements CompetitionScoreTimesPort {

    private final CompetitionJpaRepository competitionRepository;

    @Override
    public ScoresOutsideTimes findScoresOutside(@NonNull Integer competitionId, @NonNull Instant start,
                                                @NonNull Instant end) {
        List<Object[]> rows = competitionRepository.findCurrentScoresOutside(competitionId,
            Timestamp.from(start), Timestamp.from(end));
        if (rows.isEmpty()) {
            return ScoresOutsideTimes.NONE;
        }
        Object[] row = rows.getFirst();
        return new ScoresOutsideTimes(longValue(row[0]), instant(row[1]), longValue(row[2]), instant(row[3]));
    }
}
