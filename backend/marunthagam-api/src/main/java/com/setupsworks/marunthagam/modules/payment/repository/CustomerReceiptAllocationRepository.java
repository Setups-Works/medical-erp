package com.setupsworks.marunthagam.modules.payment.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.CustomerReceiptAllocation;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CustomerReceiptAllocationRepository extends SettlementAllocationRepository<CustomerReceiptAllocation> {

    @Override
    @Query("""
            select a.documentId as documentId, a.invoiceId as invoiceId, a.amount as amount
              from CustomerReceiptAllocation a join CustomerReceipt d on d.id = a.documentId and d.tenantId = a.tenantId
             where a.tenantId = :tenantId and d.partyId in :partyIds and d.status <> 'REVERSED'
             order by a.createdAt, a.id""")
    List<Line> findLinesOfParties(@Param("tenantId") UUID tenantId, @Param("partyIds") Collection<UUID> partyIds);
}
