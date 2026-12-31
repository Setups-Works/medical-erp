package com.setupsworks.marunthagam.modules.compliance.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.Prescription;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The prescription vault. Every query names the tenant; row-level security is the safety net behind it. */
public interface PrescriptionRepository
        extends JpaRepository<Prescription, UUID>, JpaSpecificationExecutor<Prescription> {

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the check that follows. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Prescription p where p.tenantId = :tenantId and p.id = :id")
    Optional<Prescription> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
