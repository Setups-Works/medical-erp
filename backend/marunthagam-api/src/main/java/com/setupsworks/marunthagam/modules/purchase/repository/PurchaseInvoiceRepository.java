package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInvoice;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Purchase invoices. Every query names the tenant; row-level security is the safety net behind it. */
public interface PurchaseInvoiceRepository
        extends JpaRepository<PurchaseInvoice, UUID>, JpaSpecificationExecutor<PurchaseInvoice> {

    @EntityGraph(attributePaths = { "branch", "supplier" })
    Optional<PurchaseInvoice> findByTenantIdAndId(UUID tenantId, UUID id);

    boolean existsByTenantIdAndId(UUID tenantId, UUID id);

    /** What this person saved with this key before. */
    @EntityGraph(attributePaths = { "branch", "supplier" })
    Optional<PurchaseInvoice> findByTenantIdAndCreatedByAndIdempotencyKey(UUID tenantId, UUID createdBy, UUID key);

    /** Locks the row for the post or reversal that follows. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from PurchaseInvoice i where i.tenantId = :tenantId and i.id = :id")
    Optional<PurchaseInvoice> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** One transaction at a time per key, until it ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    /** The supplier's number on a live invoice of this financial year. */
    @Query("""
            select count(i) > 0 from PurchaseInvoice i
             where i.tenantId = :tenantId and i.supplier.id = :supplierId and i.fyId = :fyId and i.status <> 'REVERSED'
               and lower(trim(i.supplierInvoiceNo)) = lower(:number)""")
    boolean supplierNumberUsed(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId,
            @Param("fyId") UUID fyId, @Param("number") String number);

    /**
     * Other live invoices of this supplier that look like the same bill (PUR-05): the same number once spaces, dashes,
     * slashes and leading zeros are ignored (any year), or the same invoice date and total under another number.
     */
    @Query(nativeQuery = true, value = """
            select doc_no from purchase_invoice
             where tenant_id = :tenantId and party_id = :supplierId and id <> :exceptId and status <> 'REVERSED'
               and (regexp_replace(regexp_replace(lower(supplier_invoice_no), '[^a-z0-9]', '', 'g'), '^0+', '')
                        = regexp_replace(regexp_replace(lower(:number), '[^a-z0-9]', '', 'g'), '^0+', '')
                    or (supplier_invoice_date = :date and grand_total = :grandTotal))
             order by doc_date desc, doc_no limit 5""")
    List<String> findLookAlikes(@Param("tenantId") UUID tenantId, @Param("supplierId") UUID supplierId,
            @Param("exceptId") UUID exceptId, @Param("number") String number, @Param("date") LocalDate date,
            @Param("grandTotal") BigDecimal grandTotal);

    @Override
    @EntityGraph(attributePaths = { "branch", "supplier" })
    Page<PurchaseInvoice> findAll(Specification<PurchaseInvoice> spec, Pageable pageable);
}
