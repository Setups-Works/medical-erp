package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.domain.Company;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CompanyRepository extends JpaRepository<Company, UUID> {
    List<Company> findByTenantIdOrderByPrimaryDescCreatedAtAscIdAsc(UUID tenantId);

    List<Company> findByTenantIdOrderByCreatedAtAscIdAsc(UUID tenantId);

    Optional<Company> findByIdAndTenantId(UUID id, UUID tenantId);

    Optional<Company> findFirstByTenantIdAndGstin(UUID tenantId, String gstin);

    Optional<Company> findFirstByTenantIdAndPrimaryTrue(UUID tenantId);
}
