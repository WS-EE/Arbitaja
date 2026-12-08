package com.arbitaja.backend.pam.adapter.out.persistence.repository;

import com.arbitaja.backend.pam.adapter.out.persistence.entity.AuditEventJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface AuditEventJpaRepository
    extends JpaRepository<AuditEventJpaEntity, Long>, JpaSpecificationExecutor<AuditEventJpaEntity> {
}
