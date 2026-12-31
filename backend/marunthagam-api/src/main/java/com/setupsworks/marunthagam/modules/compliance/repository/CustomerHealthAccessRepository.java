package com.setupsworks.marunthagam.modules.compliance.repository;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.compliance.domain.CustomerHealthAccess;

import org.springframework.data.jpa.repository.JpaRepository;

/** The access log of the health notes: insert only. */
public interface CustomerHealthAccessRepository extends JpaRepository<CustomerHealthAccess, UUID> {
}
