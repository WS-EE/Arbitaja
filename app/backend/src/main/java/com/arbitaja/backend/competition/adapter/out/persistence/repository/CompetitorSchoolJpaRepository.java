package com.arbitaja.backend.competition.adapter.out.persistence.repository;

import com.arbitaja.backend.competition.adapter.out.persistence.entity.CompetitorSchoolJpaEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface CompetitorSchoolJpaRepository extends JpaRepository<CompetitorSchoolJpaEntity, Integer> {
    Optional<CompetitorSchoolJpaEntity> findByName(String name);

    Page<CompetitorSchoolJpaEntity> findByNameContainingIgnoreCase(String search, Pageable pageable);

    @Query(value = "SELECT COUNT(*) FROM personal_data WHERE school_id = :schoolId", nativeQuery = true)
    long countPersonalDataInSchool(@Param("schoolId") Integer schoolId);
}

