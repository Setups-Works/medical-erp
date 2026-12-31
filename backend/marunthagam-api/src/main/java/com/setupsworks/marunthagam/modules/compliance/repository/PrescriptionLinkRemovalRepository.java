package com.setupsworks.marunthagam.modules.compliance.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionLinkRemoval;

import org.springframework.data.jpa.repository.JpaRepository;

/** The history of wrong links: insert only. */
public interface PrescriptionLinkRemovalRepository extends JpaRepository<PrescriptionLinkRemoval, UUID> {

    List<PrescriptionLinkRemoval> findByTenantIdAndPrescriptionIdOrderByRemovedAtDescIdDesc(UUID tenantId, UUID prescriptionId);
}
