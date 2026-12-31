package com.setupsworks.marunthagam.modules.compliance.repository;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.PrescriptionAccess;

import org.springframework.data.jpa.repository.JpaRepository;

/** The access log of the prescription vault: insert only. */
public interface PrescriptionAccessRepository extends JpaRepository<PrescriptionAccess, UUID> {
}
