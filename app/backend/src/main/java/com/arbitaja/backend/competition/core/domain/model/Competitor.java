package com.arbitaja.backend.competition.core.domain.model;

import lombok.*;

/**
 * Core domain model for competitor management.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
public class Competitor {

    private Integer id;
    private String alias;
    private Integer publicDisplayNameType;
    /**
     * The competitor's current data: the linked user's when linked, else its own (spec 0034). The id is always the
     * competitor's own personal data row.
     */
    private CompetitorPersonalData personalData;
    /** The linked user (spec 0034), or null. */
    private Integer userId;
    private String username;

    public boolean isLinked() {
        return userId != null;
    }
}

