package com.setupsworks.marunthagam.modules.compliance.repository;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.ComplianceMedicine;

import org.springframework.data.jpa.repository.JpaRepository;

/** Only to point an entry at a medicine the catalog module has already confirmed. */
public interface ComplianceMedicineRepository extends JpaRepository<ComplianceMedicine, UUID> {
}
