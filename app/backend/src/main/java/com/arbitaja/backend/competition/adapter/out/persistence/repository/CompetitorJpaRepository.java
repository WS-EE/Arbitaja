package com.arbitaja.backend.competition.adapter.out.persistence.repository;

import com.arbitaja.backend.competition.adapter.out.persistence.entity.CompetitorJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;


public interface CompetitorJpaRepository extends JpaRepository<CompetitorJpaEntity, Integer> {

    CompetitorJpaEntity findByAlias(String alias);

    @Query(value = "SELECT EXISTS (SELECT 1 FROM scoring_history WHERE competitor_id = :competitorId UNION ALL SELECT 1 FROM scoring_history_deleted WHERE competitor_id = :competitorId)",
        nativeQuery = true)
    boolean existsScoringHistoryForCompetitor(@Param("competitorId") Integer competitorId);

    // A competitor without scores may still have check runs and holds (spec 0023): state, not scores.
    @org.springframework.data.jpa.repository.Modifying
    @Query(value = "DELETE FROM scoring_check_run WHERE competitor_id = :competitorId", nativeQuery = true)
    void deleteCheckRuns(@Param("competitorId") Integer competitorId);

    @org.springframework.data.jpa.repository.Modifying
    @Query(value = "DELETE FROM scoring_hold WHERE competitor_id = :competitorId", nativeQuery = true)
    void deleteHolds(@Param("competitorId") Integer competitorId);
}
