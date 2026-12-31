package com.setupsworks.marunthagam.modules.returns.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.ReturnStaff;

import org.springframework.data.repository.Repository;

/** Reads the names of the people behind an inspection or a print; nothing is written here. */
public interface ReturnStaffRepository extends Repository<ReturnStaff, UUID> {

    List<ReturnStaff> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);
}
