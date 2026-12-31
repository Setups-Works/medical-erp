package com.setupsworks.marunthagam.modules.taxation.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.domain.Gstr2bInvoice;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Supplier invoices imported from GSTR-2B (GST-05). Every query names the tenant. */
public interface Gstr2bInvoiceRepository extends JpaRepository<Gstr2bInvoice, UUID> {

    @Query("""
            select i from Gstr2bInvoice i
             where i.tenantId = :tenantId and i.companyId = :companyId and i.period = :period
             order by i.supplierGstin, i.invoiceNo""")
    List<Gstr2bInvoice> findOfMonth(@Param("tenantId") UUID tenantId, @Param("companyId") UUID companyId,
            @Param("period") String period);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            delete from Gstr2bInvoice i
             where i.tenantId = :tenantId and i.companyId = :companyId and i.period = :period""")
    void removeMonth(@Param("tenantId") UUID tenantId, @Param("companyId") UUID companyId,
            @Param("period") String period);
}
