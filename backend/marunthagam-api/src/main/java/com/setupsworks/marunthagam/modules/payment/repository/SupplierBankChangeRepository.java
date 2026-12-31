package com.setupsworks.marunthagam.modules.payment.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.SupplierBankChange;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Requests to change a supplier's bank account; at most one per supplier is waiting. */
public interface SupplierBankChangeRepository extends JpaRepository<SupplierBankChange, UUID> {

    @Query("""
            select c from SupplierBankChange c
             where c.tenantId = :tenantId and c.supplierId = :supplierId and c.status = 'PENDING'""")
    Optional<SupplierBankChange> findWaiting(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId);

    Optional<SupplierBankChange> findByTenantIdAndSupplierIdAndId(UUID tenantId, UUID supplierId, UUID id);
}
