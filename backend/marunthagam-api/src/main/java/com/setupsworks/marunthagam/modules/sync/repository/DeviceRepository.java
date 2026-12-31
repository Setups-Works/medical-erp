package com.setupsworks.marunthagam.modules.sync.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sync.domain.Device;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Every query names the tenant explicitly; RLS is the safety net (MULTI_TENANCY.md). */
public interface DeviceRepository extends JpaRepository<Device, UUID> {

    Page<Device> findByTenantIdOrderByCreatedAtDescIdDesc(UUID tenantId, Pageable pageable);

    Optional<Device> findByIdAndTenantId(UUID id, UUID tenantId);

    boolean existsByTenantIdAndBranchIdAndStatusAndNameIgnoreCase(UUID tenantId, UUID branchId, Device.Status status,
            String name);

    boolean existsByTenantIdAndBranchIdAndStatusAndNameIgnoreCaseAndIdNot(UUID tenantId, UUID branchId,
            Device.Status status, String name, UUID id);

    boolean existsByTenantIdAndCounterIdAndStatus(UUID tenantId, UUID counterId, Device.Status status);

    long countByTenantIdAndStatus(UUID tenantId, Device.Status status);
}
