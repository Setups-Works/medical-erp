package com.setupsworks.marunthagam.modules.payment.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.PaymentGatewayWebhook;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The provider's call carries no sign-in, so its webhook is found by id alone: the id names the business. */
public interface PaymentGatewayWebhookRepository extends JpaRepository<PaymentGatewayWebhook, UUID> {

    Optional<PaymentGatewayWebhook> findByTenantId(UUID tenantId);

    /** Not an edit: the version stays, and calls that arrive together never refuse each other. */
    @Modifying
    @Query("update PaymentGatewayWebhook w set w.lastEventAt = :at where w.tenantId = :tenantId and w.id = :id")
    void called(@Param("tenantId") UUID tenantId, @Param("id") UUID id, @Param("at") Instant at);
}
