package com.setupsworks.marunthagam.modules.purchase.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseBranch;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.repository.Repository;

/** Branches as purchase shows them, read only. */
public interface PurchaseBranchRepository extends Repository<PurchaseBranch, UUID> {

    Optional<PurchaseBranch> findByTenantIdAndId(UUID tenantId, UUID id);

    @Query(nativeQuery = true, value = "select b.state_code from branch b where b.tenant_id = :tenantId and b.id = :id")
    String findStateCode(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
