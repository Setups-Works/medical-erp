package com.setupsworks.marunthagam.modules.returns.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.ReturnBatch;

import org.springframework.data.repository.Repository;

/** Batches by id, read only. The inventory facade has already said whether each one may be used. */
public interface ReturnBatchRepository extends Repository<ReturnBatch, UUID> {

    List<ReturnBatch> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    /** Points at the batch without reading it. */
    ReturnBatch getReferenceById(UUID id);
}
