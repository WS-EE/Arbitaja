package com.arbitaja.backend.competition.adapter.out.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/**
 * The {@code competition_competitor_person} view (spec 0034): the data a competition shows for one of its
 * competitors, its kept data, else the linked user's, else the competitor's own, with the display name. Read-only.
 */
@Entity
@Immutable
@Table(name = "competition_competitor_person")
@Getter
@NoArgsConstructor
public class CompetitionCompetitorPersonJpaEntity {

    @Id
    @Column(name = "membership_id")
    private Integer membershipId;

    @Column(name = "competition_id", insertable = false, updatable = false)
    private Integer competitionId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "competition_id")
    private CompetitionJpaEntity competition;

    @Column(name = "competitor_id")
    private Integer competitorId;

    @Column(name = "user_id")
    private Integer userId;

    @Column(name = "alias")
    private String alias;

    @Column(name = "public_display_name_type")
    private Integer publicDisplayNameType;

    @Column(name = "full_name")
    private String fullName;

    @Column(name = "email")
    private String email;

    @Column(name = "school_id")
    private Integer schoolId;

    @Column(name = "school_name")
    private String schoolName;

    @Column(name = "display_name")
    private String displayName;

    @Column(name = "is_kept")
    private boolean kept;
}
