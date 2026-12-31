package com.setupsworks.marunthagam.modules.sales.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.InvoiceDispatch;

import org.springframework.data.jpa.repository.JpaRepository;

public interface InvoiceDispatchRepository extends JpaRepository<InvoiceDispatch, UUID> {

    Optional<InvoiceDispatch> findByTenantIdAndInvoiceId(UUID tenantId, UUID invoiceId);
}
