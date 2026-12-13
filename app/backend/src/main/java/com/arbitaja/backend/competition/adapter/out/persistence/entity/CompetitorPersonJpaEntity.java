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
 * The {@code competitor_person} view (spec 0034): a competitor's current data, the linked user's when linked, else
 * its own. Read-only; competitors are written through {@link CompetitorJpaEntity}.
 */
@Entity
@Immutable
@Table(name = "competitor_person")
@Getter
@NoArgsConstructor
public class CompetitorPersonJpaEntity {

    @Id
    @Column(name = "competitor_id")
    private Integer competitorId;

    @Column(name = "user_id")
    private Integer userId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", insertable = false, updatable = false)
    private CompetitionOrganizerJpaEntity linkedUser;

    /** The competitor's own personal data row; its values show only while unlinked. */
    @Column(name = "personal_data_id")
    private Integer personalDataId;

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
}
