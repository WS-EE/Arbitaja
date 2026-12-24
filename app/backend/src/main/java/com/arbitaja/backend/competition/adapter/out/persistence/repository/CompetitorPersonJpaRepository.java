package com.arbitaja.backend.competition.adapter.out.persistence.repository;

import com.arbitaja.backend.competition.adapter.out.persistence.entity.CompetitorPersonJpaEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/** Reads the {@code competitor_person} view (spec 0034). */
public interface CompetitorPersonJpaRepository extends JpaRepository<CompetitorPersonJpaEntity, Integer> {

    @Query("SELECT p FROM CompetitorPersonJpaEntity p "
        + "WHERE (:userId IS NULL OR p.userId = :userId) "
        + "AND (:search = '' "
        + "OR LOWER(p.alias) LIKE LOWER(CONCAT('%', :search, '%')) "
        + "OR LOWER(p.fullName) LIKE LOWER(CONCAT('%', :search, '%')))")
    Page<CompetitorPersonJpaEntity> findBySearchTerm(@Param("search") String search, @Param("userId") Integer userId,
                                                     Pageable pageable);

    @Query("SELECT p FROM CompetitorPersonJpaEntity p WHERE p.competitorId IN "
        + "(SELECT cc.competitor.id FROM CompetitorCompetitionJpaEntity cc WHERE cc.competition.id = :competitionId AND cc.competition.deletedAt IS NULL)")
    List<CompetitorPersonJpaEntity> findByCompetitionId(@Param("competitionId") Integer competitionId);
}
