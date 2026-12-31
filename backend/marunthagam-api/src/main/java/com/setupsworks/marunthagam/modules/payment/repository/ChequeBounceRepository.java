package com.setupsworks.marunthagam.modules.payment.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.ChequeBounce;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

/** Bounced cheques; at most one per receipt. */
public interface ChequeBounceRepository extends JpaRepository<ChequeBounce, UUID> {

    Optional<ChequeBounce> findByTenantIdAndReceiptId(UUID tenantId, UUID receiptId);

    List<ChequeBounce> findByTenantIdOrderByBouncedOnDescIdDesc(UUID tenantId, Limit limit);

    List<ChequeBounce> findByTenantIdAndCustomerIdOrderByBouncedOnDescIdDesc(UUID tenantId, UUID customerId, Limit limit);

    int countByTenantIdAndCustomerId(UUID tenantId, UUID customerId);
}
