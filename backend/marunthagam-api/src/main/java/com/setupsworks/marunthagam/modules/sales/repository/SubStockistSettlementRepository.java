package com.setupsworks.marunthagam.modules.sales.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.SubStockistSettlement;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SubStockistSettlementRepository extends JpaRepository<SubStockistSettlement, UUID> {

    @Query("""
            select s from SubStockistSettlement s where s.tenantId = :tenantId and s.subStockistId = :ownerId
             order by s.from desc, s.id desc""")
    List<SubStockistSettlement> findLatest(@Param("tenantId") UUID tenantId, @Param("ownerId") UUID ownerId);

    Optional<SubStockistSettlement> findByTenantIdAndSubStockistIdAndId(UUID tenantId, UUID subStockistId, UUID id);

    /** The settlement an Idempotency-Key already made. */
    Optional<SubStockistSettlement> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID key);
}
