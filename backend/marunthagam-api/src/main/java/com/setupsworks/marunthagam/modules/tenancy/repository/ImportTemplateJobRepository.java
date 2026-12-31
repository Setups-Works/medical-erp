package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.domain.ImportTemplateJob;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ImportTemplateJobRepository extends JpaRepository<ImportTemplateJob, UUID> {

    Optional<ImportTemplateJob> findByIdAndTenantId(UUID id, UUID tenantId);

    List<ImportTemplateJob> findTop20ByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}
