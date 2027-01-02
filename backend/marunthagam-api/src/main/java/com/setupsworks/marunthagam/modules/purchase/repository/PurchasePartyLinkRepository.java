package com.setupsworks.marunthagam.modules.purchase.repository;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInvoice;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.repository.Repository;

/**
 * The purchase tables that point at a supplier (Party merge, PTY-31): counting them and re-pointing them to the
 * survivor. Only {@code party_id} changes; a posted document keeps its own snapshots, number, date and totals.
 */
public interface PurchasePartyLinkRepository extends Repository<PurchaseInvoice, UUID> {

    @Query("select count(i) from PurchaseInvoice i where i.tenantId = :tenantId and i.supplier.id = :partyId")
    long countInvoices(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId);

    @Query(nativeQuery = true, value = """
            select count(*) from purchase_order where tenant_id = :tenantId and party_id = :partyId""")
    long countOrders(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId);

    @Query(nativeQuery = true, value = """
            select count(*) from goods_receipt where tenant_id = :tenantId and party_id = :partyId""")
    long countReceipts(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId);

    @Query(nativeQuery = true, value = """
            select count(*) from supplier_item_rate where tenant_id = :tenantId and party_id = :partyId""")
    long countRates(@Param("tenantId") UUID tenantId, @Param("partyId") UUID partyId);

    /**
     * Supplier invoice numbers that both suppliers booked in the same financial year (ignoring case and spaces,
     * reversed ones aside): moving them together would break the one-number-per-supplier rule.
     */
    @Query("""
            select count(m) from PurchaseInvoice m
              join PurchaseInvoice k on k.tenantId = m.tenantId and k.supplier.id = :keepId and k.fyId = m.fyId
               and lower(trim(k.supplierInvoiceNo)) = lower(trim(m.supplierInvoiceNo)) and k.status <> 'REVERSED'
             where m.tenantId = :tenantId and m.supplier.id = :mergedId and m.status <> 'REVERSED'""")
    long countClashingInvoiceNumbers(@Param("tenantId") UUID tenantId, @Param("keepId") UUID keepId,
            @Param("mergedId") UUID mergedId);

    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            update purchase_invoice set party_id = :keepId where tenant_id = :tenantId and party_id = :mergedId""")
    int repointInvoices(@Param("tenantId") UUID tenantId, @Param("keepId") UUID keepId, @Param("mergedId") UUID mergedId);

    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            update purchase_order set party_id = :keepId where tenant_id = :tenantId and party_id = :mergedId""")
    int repointOrders(@Param("tenantId") UUID tenantId, @Param("keepId") UUID keepId, @Param("mergedId") UUID mergedId);

    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            update goods_receipt set party_id = :keepId where tenant_id = :tenantId and party_id = :mergedId""")
    int repointReceipts(@Param("tenantId") UUID tenantId, @Param("keepId") UUID keepId, @Param("mergedId") UUID mergedId);

    /** The merged supplier's prices: a medicine the survivor already has a rate for keeps the survivor's rate. */
    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            update supplier_item_rate r set party_id = :keepId
             where r.tenant_id = :tenantId and r.party_id = :mergedId
               and not exists (select 1 from supplier_item_rate k where k.tenant_id = r.tenant_id
                    and k.party_id = :keepId and k.item_id = r.item_id)""")
    int repointRates(@Param("tenantId") UUID tenantId, @Param("keepId") UUID keepId, @Param("mergedId") UUID mergedId);
}
