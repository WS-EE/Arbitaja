package com.arbitaja.backend.scoring.adapter.out.persistence.repository;

import com.arbitaja.backend.scoring.adapter.out.persistence.entity.ScoringCompetitorJpaEntity;
import com.arbitaja.backend.scoring.adapter.out.persistence.projection.ScoringCompetitorProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ScoringCompetitorLookupJpaRepository extends JpaRepository<ScoringCompetitorJpaEntity, Integer> {

    String COMPETITION_PERSON = """
        SELECT p.competitor_id            AS id,
               p.alias                    AS alias,
               p.public_display_name_type AS publicDisplayNameType,
               p.full_name                AS fullName,
               p.school_name              AS schoolName,
               p.display_name             AS displayName
        FROM competition co
        JOIN competition_competitor_person p ON p.competition_id = co.id
        WHERE co.id = :competitionId AND co.deleted_at IS NULL
    """;

    @Query(value = COMPETITION_PERSON, nativeQuery = true)
    List<ScoringCompetitorProjection> findByCompetitionId(@Param("competitionId") Integer competitionId);

    @Query(value = COMPETITION_PERSON + " AND p.competitor_id = :competitorId", nativeQuery = true)
    Optional<ScoringCompetitorProjection> findInCompetition(@Param("competitionId") Integer competitionId,
                                                            @Param("competitorId") Integer competitorId);

    @Query(value = """
        SELECT p.competitor_id            AS id,
               p.alias                    AS alias,
               p.public_display_name_type AS publicDisplayNameType,
               p.full_name                AS fullName,
               p.school_name              AS schoolName,
               p.display_name             AS displayName
        FROM competitor_person p
        WHERE p.competitor_id = :competitorId
    """, nativeQuery = true)
    Optional<ScoringCompetitorProjection> findPersonById(@Param("competitorId") Integer competitorId);

    @Query(value = """
        SELECT (COUNT(*) > 0)
        FROM competitor_competition cc
        WHERE cc.competition_id = :competitionId AND cc.competitor_id = :competitorId
    """, nativeQuery = true)
    boolean existsCompetitorInCompetition(@Param("competitionId") Integer competitionId, @Param("competitorId") Integer competitorId);
}
