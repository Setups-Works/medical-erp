package com.setupsworks.marunthagam.modules.payment.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.OnlinePaymentRequest;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OnlinePaymentRequestRepository
        extends JpaRepository<OnlinePaymentRequest, UUID>, JpaSpecificationExecutor<OnlinePaymentRequest> {

    /** One transaction at a time per key, until it ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    /** One transaction at a time works on a provider's payment id or a credit note. */
    default void serialize(UUID tenantId, String subject) {
        lock(tenantId + ":online-payment:" + subject);
    }

    Optional<OnlinePaymentRequest> findByTenantIdAndId(UUID tenantId, UUID id);

    Optional<OnlinePaymentRequest> findByTenantIdAndIdempotencyKey(UUID tenantId, String key);

    Optional<OnlinePaymentRequest> findFirstByTenantIdAndLinkId(UUID tenantId, String linkId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from OnlinePaymentRequest r where r.tenantId = :tenantId and r.id = :id")
    Optional<OnlinePaymentRequest> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** The paid request with this provider payment id. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from OnlinePaymentRequest r where r.tenantId = :tenantId and r.paymentId = :paymentId")
    Optional<OnlinePaymentRequest> findPaidForUpdate(@Param("tenantId") UUID tenantId,
            @Param("paymentId") String paymentId);
}
