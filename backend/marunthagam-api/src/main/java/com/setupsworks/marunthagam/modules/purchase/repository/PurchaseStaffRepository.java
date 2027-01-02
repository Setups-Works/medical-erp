package com.setupsworks.marunthagam.modules.purchase.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseStaff;

import org.springframework.data.repository.Repository;

/** The names of the people on purchase documents, read only. */
public interface PurchaseStaffRepository extends Repository<PurchaseStaff, UUID> {

    List<PurchaseStaff> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);
}
