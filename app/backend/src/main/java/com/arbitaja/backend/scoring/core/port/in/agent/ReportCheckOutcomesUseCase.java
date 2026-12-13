package com.arbitaja.backend.scoring.core.port.in.agent;

import lombok.Builder;
import lombok.NonNull;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * An agent's outcomes (spec 0023): each is stored as the latest run and, when it changes the score and no
 * judge holds the criterion, recorded in the scoring history.
 */
public interface ReportCheckOutcomesUseCase {

    int MAX_BATCH = 100;

    @Builder(toBuilder = true)
    record ReportedOutcome(UUID runId, Integer checkId, Integer competitorId, Instant startedAt, Integer durationMs,
                           String outcome, String stdout, String stderr) {
    }

    enum Status { RECORDED, UNCHANGED, HELD, REFUSED }

    record Result(UUID runId, Status status, String message) {
    }

    List<Result> report(@NonNull AgentRequest request, @NonNull List<ReportedOutcome> outcomes);
}
