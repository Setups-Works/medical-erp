package com.setupsworks.marunthagam.modules.payment.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.OnlinePaymentRefund;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OnlinePaymentRefundRepository extends JpaRepository<OnlinePaymentRefund, UUID> {

    Optional<OnlinePaymentRefund> findByTenantIdAndIdempotencyKey(UUID tenantId, String key);

    Optional<OnlinePaymentRefund> findFirstByTenantIdAndProviderRefundId(UUID tenantId, String providerRefundId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from OnlinePaymentRefund f where f.tenantId = :tenantId and f.id = :id")
    Optional<OnlinePaymentRefund> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Oldest first. */
    List<OnlinePaymentRefund> findByTenantIdAndRequestIdInOrderByCreatedAtAscIdAsc(UUID tenantId,
            Collection<UUID> requestIds);

    /** What has been, or may still be, paid out online for a credit note. */
    @Query("""
            select coalesce(sum(f.amount), 0) from OnlinePaymentRefund f
             where f.tenantId = :tenantId and f.creditNoteId = :creditNoteId and f.status <> 'FAILED'""")
    BigDecimal sumPaidOut(@Param("tenantId") UUID tenantId, @Param("creditNoteId") UUID creditNoteId);
}
