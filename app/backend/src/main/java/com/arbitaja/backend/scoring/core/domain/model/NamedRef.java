package com.arbitaja.backend.scoring.core.domain.model;

/**
 * An id with a display name, for filter lists and summaries.
 *
 * @param active      false for a removed competitor or an unlinked criterion
 * @param totalPoints a criterion's total, for the points fields' maximum; null for competitors
 * @param manual      whether a criterion is scored by hand only (no check may test it); null for competitors
 *                    and in summaries
 */
public record NamedRef(Integer id, String name, boolean active, Double totalPoints, Boolean manual) {
}
