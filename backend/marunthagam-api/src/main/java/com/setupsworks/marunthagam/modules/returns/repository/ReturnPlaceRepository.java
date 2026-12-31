package com.setupsworks.marunthagam.modules.returns.repository;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.ReturnPlace;

import org.springframework.data.repository.Repository;

/** A link to the branch; the tenancy facade has already said that it exists. */
public interface ReturnPlaceRepository extends Repository<ReturnPlace, UUID> {

    ReturnPlace getReferenceById(UUID id);

    boolean existsByTenantIdAndId(UUID tenantId, UUID id);
}
