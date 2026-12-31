package com.setupsworks.marunthagam.modules.sales.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.CustomerSalesSetup;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CustomerSalesSetupRepository extends JpaRepository<CustomerSalesSetup, UUID> {

    /** {@code customerId} is the key. */
    Optional<CustomerSalesSetup> findByTenantIdAndId(UUID tenantId, UUID customerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from CustomerSalesSetup s where s.tenantId = :tenantId and s.id = :customerId")
    Optional<CustomerSalesSetup> findForUpdate(@Param("tenantId") UUID tenantId, @Param("customerId") UUID customerId);
}
