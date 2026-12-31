package com.setupsworks.marunthagam.modules.accounting.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.AdvanceTaxPayment;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AdvanceTaxPaymentRepository extends JpaRepository<AdvanceTaxPayment, UUID> {

    Optional<AdvanceTaxPayment> findByTenantIdAndId(UUID tenantId, UUID id);

    List<AdvanceTaxPayment> findByTenantIdAndPanAndTaxYearOrderByPaidOnAscCreatedAtAsc(UUID tenantId, String pan,
            int taxYear);
}
