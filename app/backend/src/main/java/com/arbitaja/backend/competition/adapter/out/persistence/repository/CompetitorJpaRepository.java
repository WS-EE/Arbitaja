package com.arbitaja.backend.competition.adapter.out.persistence.repository;

import com.arbitaja.backend.competition.adapter.out.persistence.entity.CompetitorJpaEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Set;

public interface CompetitorJpaRepository extends JpaRepository<CompetitorJpaEntity, Integer> {

    @Query(value = """
    SELECT c.id AS id, c.public_display_name_type AS public_display_name_type, c.alias AS alias, c.personal_data_id AS personal_data_id
    FROM competition co
    JOIN competitor_competition cc ON co.id = cc.competition_id
    JOIN competitor c ON cc.competitor_id = c.id
    WHERE co.id = :competitionId
""", nativeQuery = true)
    Set<CompetitorJpaEntity> findByCompetitionId(Integer competitionId);

    CompetitorJpaEntity findByAlias(String alias);

    @Query("SELECT c FROM CompetitorJpaEntity c LEFT JOIN c.personalData pd " +
           "WHERE (:search IS NULL OR :search = '' " +
           "OR LOWER(c.alias) LIKE LOWER(CONCAT('%', :search, '%')) " +
           "OR LOWER(pd.fullName) LIKE LOWER(CONCAT('%', :search, '%')))")
    Page<CompetitorJpaEntity> findBySearchTerm(@Param("search") String search, Pageable pageable);

    @Query(value = "SELECT EXISTS (SELECT 1 FROM scoring_history sh WHERE sh.competitor_id = :competitorId)",
        nativeQuery = true)
    boolean existsScoringHistoryForCompetitor(@Param("competitorId") Integer competitorId);

    /**
     * Removes the competitor's scoring group structures (the competition module does not map
     * that table, so it is deleted here explicitly).
     */
    @Modifying
    @Query(value = "DELETE FROM scoring_groups_structure WHERE competitor_id = :competitorId", nativeQuery = true)
    void deleteScoringGroupsForCompetitor(@Param("competitorId") Integer competitorId);
}
