package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.branchclone.BranchCloner;
import com.setupsworks.marunthagam.modules.catalog.domain.Rack;
import com.setupsworks.marunthagam.modules.catalog.repository.RackRepository;

import org.springframework.stereotype.Component;

/** Racks and shelves of a branch are copied to a new branch (PLT-31); the items on them are not, stock stays where it is. */
@Component
class RackBranchCloner implements BranchCloner {

    private final RackRepository racks;

    RackBranchCloner(RackRepository racks) {
        this.racks = racks;
    }

    @Override
    public String code() {
        return "RACKS";
    }

    @Override
    public String label() {
        return "Racks and shelves";
    }

    @Override
    public String description() {
        return "The rack codes, names and shelf notes. Which items sit on them is not copied.";
    }

    @Override
    public long count(UUID tenantId, UUID branchId) {
        return racks.countByTenantIdAndBranchId(tenantId, branchId);
    }

    @Override
    public Outcome copy(UUID tenantId, UUID source, UUID target, UUID by, Instant now) {
        List<Rack> copies = racks.findByTenantIdAndBranchIdOrderByCode(tenantId, source).stream()
                .map(r -> r.copyTo(target, by, now)).toList();
        racks.saveAllAndFlush(copies);
        return new Outcome(copies.size(), 0, null);
    }
}
