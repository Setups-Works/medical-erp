package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseLine;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The lines of purchase invoices. */
public interface PurchaseLineRepository extends JpaRepository<PurchaseLine, UUID> {

    interface ItemRate {

        UUID getItemId();

        BigDecimal getRate();
    }

    /** The rate on the newest posted purchase of each medicine from this supplier. */
    @Query(nativeQuery = true, value = """
            select distinct on (l.item_id) l.item_id as "itemId", l.rate as "rate" from purchase_line l
              join purchase_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
             where i.tenant_id = :tenantId and i.party_id = :supplierId and i.status = 'POSTED'
               and l.item_id in (:itemIds)
             order by l.item_id, i.doc_date desc, i.id desc""")
    List<ItemRate> findLastRates(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId,
            @Param("itemIds") Collection<UUID> itemIds);

    @EntityGraph(attributePaths = "item")
    List<PurchaseLine> findByTenantIdAndInvoiceIdOrderByLineNo(UUID tenantId, UUID invoiceId);
}
