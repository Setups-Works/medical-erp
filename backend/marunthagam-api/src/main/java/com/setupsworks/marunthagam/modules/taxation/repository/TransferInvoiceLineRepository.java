package com.setupsworks.marunthagam.modules.taxation.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.domain.TransferInvoiceLine;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Lines of transfer tax invoices. */
public interface TransferInvoiceLineRepository extends JpaRepository<TransferInvoiceLine, UUID> {

    @Query("""
            select l from TransferInvoiceLine l
             where l.tenantId = :tenantId and l.invoiceId = :invoiceId order by l.lineNo""")
    List<TransferInvoiceLine> findOfInvoice(@Param("tenantId") UUID tenantId, @Param("invoiceId") UUID invoiceId);
}
