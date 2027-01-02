package com.setupsworks.marunthagam.modules.tenancy.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.domain.Branch;
import com.setupsworks.marunthagam.modules.tenancy.domain.Company;
import com.setupsworks.marunthagam.modules.tenancy.domain.Licence;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LicenceRepository extends JpaRepository<Licence, UUID> {
    List<Licence> findByTenantIdAndCompanyIdAndBranchIdIsNull(UUID tenantId, UUID companyId);

    Optional<Licence> findByTenantIdAndCompanyIdAndKindAndBranchIdIsNull(UUID tenantId, UUID companyId, Licence.Kind kind);

    List<Licence> findByTenantIdAndBranchId(UUID tenantId, UUID branchId);

    List<Licence> findByTenantIdAndBranchIdIn(UUID tenantId, java.util.Collection<UUID> branchIds);
}
