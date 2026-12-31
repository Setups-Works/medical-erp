package com.setupsworks.marunthagam.modules.payment.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.PaymentGatewayConnection;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentGatewayConnectionRepository extends JpaRepository<PaymentGatewayConnection, UUID> {

    /** One transaction at a time per key, until it ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    Optional<PaymentGatewayConnection> findByTenantId(UUID tenantId);
}
