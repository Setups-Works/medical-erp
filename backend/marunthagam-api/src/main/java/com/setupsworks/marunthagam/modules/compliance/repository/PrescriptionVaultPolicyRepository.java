package com.setupsworks.marunthagam.modules.compliance.repository;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionVaultPolicy;

import org.springframework.data.jpa.repository.JpaRepository;

/** One row per business, keyed by its tenant id. */
public interface PrescriptionVaultPolicyRepository extends JpaRepository<PrescriptionVaultPolicy, UUID> {
}
