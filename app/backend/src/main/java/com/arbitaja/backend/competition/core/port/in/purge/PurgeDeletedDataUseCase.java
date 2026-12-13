package com.arbitaja.backend.competition.core.port.in.purge;

import com.arbitaja.backend.competition.core.domain.model.PurgeResult;

/**
 * The daily purge (spec 0024): removes for good deleted competitions and deleted score rows whose deletion
 * is older than {@code DELETED_DATA_RETENTION_DAYS}, with the competitors and criteria nothing else uses.
 */
public interface PurgeDeletedDataUseCase {

    PurgeResult purge();
}
