package com.setupsworks.marunthagam.modules.sales.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.SalePharmacist;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface SalePharmacistRepository extends Repository<SalePharmacist, UUID> {

    Optional<SalePharmacist> findByTenantIdAndIdAndActiveTrue(UUID tenantId, UUID id);

    /** Every branch's: the service picks who works where. */
    @Query("select p from SalePharmacist p where p.tenantId = :tenantId and p.active = true order by lower(p.name), p.id")
    List<SalePharmacist> findActive(@Param("tenantId") UUID tenantId);
}
