package com.arbitaja.backend.competition.adapter.in.scheduling;

import com.arbitaja.backend.competition.core.port.in.purge.PurgeDeletedDataUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the purge of deleted data once a day (spec 0024), at {@code app.deleted-data.purge-cron}. A competition
 * that fails is logged by the purge and tried again the next day, without stopping the others (spec 0041); this
 * catches only a failure of the run as a whole.
 */
@Component
@RequiredArgsConstructor
@Log4j2
public class DeletedDataPurgeJob {

    private final PurgeDeletedDataUseCase purgeDeletedData;

    @Scheduled(cron = "${app.deleted-data.purge-cron:0 30 3 * * *}")
    public void run() {
        try {
            purgeDeletedData.purge();
        } catch (RuntimeException e) {
            log.error("The purge of deleted data failed; it is tried again on the next run", e);
        }
    }
}
