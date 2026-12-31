package com.setupsworks.marunthagam.modules.returns.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.ReturnItem;

import org.springframework.data.repository.Repository;

/** Medicines by id, read only. The catalog facade has already said whether each one may be used. */
public interface ReturnItemRepository extends Repository<ReturnItem, UUID> {

    List<ReturnItem> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);
}
