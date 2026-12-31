package com.setupsworks.marunthagam.modules.sales.repository;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.DeliverySettlement;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliverySettlementRepository extends JpaRepository<DeliverySettlement, UUID> {

    boolean existsByTenantIdAndIdempotencyKey(UUID tenantId, UUID idempotencyKey);
}
