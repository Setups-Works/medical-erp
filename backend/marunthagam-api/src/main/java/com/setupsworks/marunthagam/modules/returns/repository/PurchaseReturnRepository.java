package com.setupsworks.marunthagam.modules.returns.repository;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.PurchaseReturn;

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

/** Returns to suppliers. Every query names the tenant; row-level security is the safety net behind it. */
public interface PurchaseReturnRepository
        extends JpaRepository<PurchaseReturn, UUID>, JpaSpecificationExecutor<PurchaseReturn> {

    interface LineCount {
        UUID getId();

        long getLineCount();
    }

    /** What the supplier last charged for the batch of a line; {@code gstRate} is null when it was never bought. */
    interface BoughtTax {
        UUID getLineId();

        BigDecimal getGstRate();

        boolean getInterState();

        boolean getTaxed();
    }

    /** The return with everything its screen shows. */
    @EntityGraph(attributePaths = { "place", "party", "bill", "lines", "lines.item", "lines.batch" })
    @Query("select r from PurchaseReturn r where r.tenantId = :tenantId and r.id = :id")
    Optional<PurchaseReturn> findWithLines(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @EntityGraph(attributePaths = { "place", "party", "bill", "lines", "lines.item", "lines.batch" })
    Optional<PurchaseReturn> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID key);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from PurchaseReturn r where r.tenantId = :tenantId and r.id = :id")
    Optional<PurchaseReturn> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** One transaction at a time per key, until it ends: a repeated request waits and then finds the first return. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    @Override
    @EntityGraph(attributePaths = { "place", "party", "bill" })
    Page<PurchaseReturn> findAll(Specification<PurchaseReturn> spec, Pageable pageable);

    @Query("""
            select l.purchaseReturn.id as id, count(l) as lineCount from PurchaseReturnLine l
             where l.tenantId = :tenantId and l.purchaseReturn.id in :ids group by l.purchaseReturn.id""")
    List<LineCount> lineCounts(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    /** From the supplier's latest posted invoice of each batch (the purchase module's tables). */
    @Query(nativeQuery = true, value = """
            select l.id as "lineId", bought.gst_rate as "gstRate", coalesce(bought.igst, 0) > 0 as "interState",
                   coalesce(bought.cgst + bought.sgst + bought.igst, 0) > 0 as "taxed"
              from purchase_return_line l
              left join lateral (
                   select pl.gst_rate, pl.cgst, pl.sgst, pl.igst
                     from purchase_line pl
                     join purchase_invoice pi on pi.id = pl.invoice_id and pi.tenant_id = pl.tenant_id
                    where pl.tenant_id = l.tenant_id and pl.batch_id = l.batch_id
                      and pi.party_id = :supplierId and pi.status = 'POSTED'
                    order by pi.posted_at desc
                    limit 1) bought on true
             where l.tenant_id = :tenantId and l.return_id = :returnId""")
    List<BoughtTax> boughtTaxes(@Param("tenantId") UUID tenantId, @Param("returnId") UUID returnId,
            @Param("supplierId") UUID supplierId);
}
