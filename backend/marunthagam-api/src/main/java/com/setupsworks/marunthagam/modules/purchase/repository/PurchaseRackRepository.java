package com.setupsworks.marunthagam.modules.purchase.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseRack;

import org.springframework.data.repository.Repository;

/** The racks goods are put on, read only. */
public interface PurchaseRackRepository extends Repository<PurchaseRack, UUID> {

    /** Codes are stored upper-case. */
    Optional<PurchaseRack> findByTenantIdAndBranchIdAndCodeAndActiveTrue(UUID tenantId, UUID branchId, String code);

    List<PurchaseRack> findByTenantIdAndBranchIdAndActiveTrueOrderByCode(UUID tenantId, UUID branchId);
}
