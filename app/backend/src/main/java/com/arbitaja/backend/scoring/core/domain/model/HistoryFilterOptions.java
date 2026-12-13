package com.arbitaja.backend.scoring.core.domain.model;

import java.util.List;

/**
 * The competitor and criterion lists of the score history filters (spec 0024): everyone and
 * everything enrolled, linked or scored in the competition, removed and unlinked ones marked.
 */
public record HistoryFilterOptions(List<NamedRef> competitors, List<NamedRef> criteria) {
}
