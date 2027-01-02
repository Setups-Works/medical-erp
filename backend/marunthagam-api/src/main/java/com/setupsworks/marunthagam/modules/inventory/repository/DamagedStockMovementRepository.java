package com.setupsworks.marunthagam.modules.inventory.repository;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.DamagedStockMovement;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DamagedStockMovementRepository extends JpaRepository<DamagedStockMovement, UUID> {

    boolean existsByTenantIdAndIdempotencyKey(UUID tenantId, UUID idempotencyKey);
}
