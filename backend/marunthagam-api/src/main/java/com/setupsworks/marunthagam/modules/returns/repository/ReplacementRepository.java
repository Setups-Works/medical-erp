package com.setupsworks.marunthagam.modules.returns.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.Replacement;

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

/**
 * Replacements, and what they need of the sales return and invoice tables. Every query names the tenant; row-level
 * security is the safety net behind it.
 */
public interface ReplacementRepository
        extends JpaRepository<Replacement, UUID>, JpaSpecificationExecutor<Replacement> {

    interface LineTotals {
        UUID getId();

        long getLineCount();

        BigDecimal getQtyDue();

        BigDecimal getQtyReplaced();
    }

    interface Counts {
        long getOpen();

        long getFulfilled();

        long getCancelled();

        BigDecimal getPending();
    }

    /** The return a promised line came back on. */
    interface ReturnOfLine {
        UUID getReturnLineId();

        UUID getReturnId();

        String getReturnNo();
    }

    /** A line of a customer's sales return and how much of it is already promised on a live replacement. */
    interface Returnable extends ReturnOfLine {
        LocalDate getReturnDate();

        UUID getBranchId();

        UUID getItemId();

        String getItemName();

        BigDecimal getQty();

        BigDecimal getPromised();
    }

    /** The replacement quantity of an item on a posted invoice, and how much of it earlier supplies already used. */
    interface Capacity {
        UUID getInvoiceId();

        String getInvoiceNo();

        LocalDate getInvoiceDate();

        UUID getItemId();

        String getItemName();

        BigDecimal getFlagged();

        BigDecimal getUsed();
    }

    @EntityGraph(attributePaths = { "place", "customer", "lines" })
    @Query("select r from Replacement r where r.tenantId = :tenantId and r.id = :id")
    Optional<Replacement> findWithLines(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    @EntityGraph(attributePaths = { "place", "customer", "lines" })
    Optional<Replacement> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID key);

    /** Locks the row until the transaction ends, so two people saving at once can't both pass the version check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Replacement r where r.tenantId = :tenantId and r.id = :id")
    Optional<Replacement> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** One transaction at a time per key, until it ends: a repeated request waits and then finds the first one. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    @Override
    @EntityGraph(attributePaths = "customer")
    Page<Replacement> findAll(Specification<Replacement> spec, Pageable pageable);

    @Query("""
            select l.replacement.id as id, count(l) as lineCount, sum(l.qtyDue) as qtyDue,
                   sum(l.qtyReplaced) as qtyReplaced
              from ReplacementLine l where l.tenantId = :tenantId and l.replacement.id in :ids
             group by l.replacement.id""")
    List<LineTotals> lineTotals(@Param("tenantId") UUID tenantId, @Param("ids") Collection<UUID> ids);

    @Query(nativeQuery = true, value = """
            select count(*) filter (where status = 'OPEN') as open, count(*) filter (where status = 'FULFILLED') as fulfilled,
                   count(*) filter (where status = 'CANCELLED') as cancelled,
                   coalesce((select sum(l.qty_due - l.qty_replaced) from replacement_line l
                               join replacement r on r.id = l.replacement_id and r.tenant_id = l.tenant_id
                              where r.tenant_id = :tenantId and r.status = 'OPEN'), 0) as pending
              from replacement where tenant_id = :tenantId""")
    Counts counts(@Param("tenantId") UUID tenantId);

    @Query(nativeQuery = true, value = """
            select rl.id as "returnLineId", sr.id as "returnId", sr.return_no as "returnNo"
              from sales_return_line rl
              join sales_return sr on sr.id = rl.return_id and sr.tenant_id = rl.tenant_id
             where rl.tenant_id = :tenantId and rl.id in (:returnLineIds)""")
    List<ReturnOfLine> returnsOf(@Param("tenantId") UUID tenantId, @Param("returnLineIds") Collection<UUID> returnLineIds);

    /** The customer's returned lines, newest first. Returns that are cancelled are left out. */
    @Query(nativeQuery = true, value = """
            select rl.id as "returnLineId", sr.id as "returnId", sr.return_no as "returnNo", sr.return_date as "returnDate",
                   sr.branch_id as "branchId", rl.item_id as "itemId", rl.item_name as "itemName", rl.qty as qty,
                   coalesce((select sum(l.qty_due) from replacement_line l
                               join replacement r on r.id = l.replacement_id and r.tenant_id = l.tenant_id
                              where l.tenant_id = rl.tenant_id and l.return_line_id = rl.id
                                and r.status <> 'CANCELLED'), 0) as promised
              from sales_return_line rl
              join sales_return sr on sr.id = rl.return_id and sr.tenant_id = rl.tenant_id
             where rl.tenant_id = :tenantId and sr.party_id = :customerId and sr.status <> 'CANCELLED'
             order by sr.return_date desc, sr.return_no desc, rl.line_no""")
    List<Returnable> returnable(@Param("tenantId") UUID tenantId, @Param("customerId") UUID customerId);

    /** Two promises for the same returned line wait for each other. */
    @Query(nativeQuery = true, value = """
            select id from sales_return_line where tenant_id = :tenantId and id in (:returnLineIds)
             order by id for update""")
    List<UUID> lockReturnLines(@Param("tenantId") UUID tenantId, @Param("returnLineIds") Collection<UUID> returnLineIds);

    /** Two supplies on the same invoice wait for each other. */
    @Query(nativeQuery = true, value = "select id from sales_invoice where tenant_id = :tenantId and id = :id for update")
    List<UUID> lockInvoice(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    String FREE = """
            select i.id as "invoiceId", i.doc_no as "invoiceNo", i.doc_date as "invoiceDate", sl.item_id as "itemId",
                   max(sl.item_name) as "itemName", sum(sl.qty) as flagged,
                   coalesce((select sum(s.qty) from replacement_supply s
                               join replacement_line l on l.id = s.line_id and l.tenant_id = s.tenant_id
                              where s.tenant_id = i.tenant_id and s.invoice_id = i.id
                                and l.item_id = sl.item_id), 0) as used
              from sales_invoice i
              join sales_line sl on sl.invoice_id = i.id and sl.tenant_id = i.tenant_id and sl.replacement
             where i.tenant_id = :tenantId and i.party_id = :customerId and i.status = 'POSTED'
               and sl.item_id in (:itemIds)""";
    String PER_ITEM = """
             group by i.id, i.tenant_id, i.doc_no, i.doc_date, sl.item_id
             order by i.doc_date desc, i.doc_no desc""";

    /** On every posted invoice of the customer, newest first. */
    @Query(nativeQuery = true, value = FREE + PER_ITEM)
    List<Capacity> capacity(@Param("tenantId") UUID tenantId, @Param("customerId") UUID customerId,
            @Param("itemIds") Collection<UUID> itemIds);

    /** On one invoice; empty when it is not a posted invoice of the customer. */
    @Query(nativeQuery = true, value = FREE + " and i.id = :invoiceId " + PER_ITEM)
    List<Capacity> capacityOn(@Param("invoiceId") UUID invoiceId, @Param("tenantId") UUID tenantId,
            @Param("customerId") UUID customerId, @Param("itemIds") Collection<UUID> itemIds);
}
