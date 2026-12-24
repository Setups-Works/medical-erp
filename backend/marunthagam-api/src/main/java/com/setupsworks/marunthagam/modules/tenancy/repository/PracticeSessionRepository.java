package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.domain.PracticeSession;

import org.springframework.data.jpa.repository.JpaRepository;

/** Every query names the tenant explicitly; RLS is the safety net (MULTI_TENANCY.md). */
public interface PracticeSessionRepository extends JpaRepository<PracticeSession, UUID> {

    Optional<PracticeSession> findFirstByTenantIdAndStatus(UUID tenantId, PracticeSession.Status status);

    Optional<PracticeSession> findFirstByTenantIdOrderByStartedAtDescIdDesc(UUID tenantId);
}
