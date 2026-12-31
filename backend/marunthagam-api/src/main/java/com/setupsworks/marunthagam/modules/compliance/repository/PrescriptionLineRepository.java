package com.setupsworks.marunthagam.modules.compliance.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionLine;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PrescriptionLineRepository extends JpaRepository<PrescriptionLine, UUID> {

    List<PrescriptionLine> findByTenantIdAndPrescriptionIdInOrderByPrescriptionIdAscLineNoAsc(UUID tenantId,
            Collection<UUID> prescriptionIds);
}
