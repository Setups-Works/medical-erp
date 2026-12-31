package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.domain.EwayBill;
import com.setupsworks.marunthagam.modules.sales.domain.EwayBillStatus;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EwayBillRepository extends JpaRepository<EwayBill, UUID> {

    /** A line of the work list: an invoice and, when there is one, its live bill. */
    interface Work {

        UUID getInvoiceId();

        String getDocNo();

        LocalDate getDocDate();

        String getCustomerName();

        String getBuyerGstin();

        BigDecimal getValue();

        UUID getBillId();

        String getStatus();

        String getEwbNo();

        LocalDate getValidUntil();

        long getVersion();
    }

    interface Counts {

        long getToPrepare();

        long getPrepared();

        long getGenerated();

        long getCancelled();
    }

    interface InvoiceLine {

        String getItemName();

        String getHsn();

        BigDecimal getQty();

        BigDecimal getTaxable();

        BigDecimal getGstRate();

        BigDecimal getIgst();
    }

    interface InvoiceTotals {

        BigDecimal getTaxable();

        BigDecimal getCgst();

        BigDecimal getSgst();

        BigDecimal getIgst();

        BigDecimal getCess();

        BigDecimal getGrand();
    }

    /** Posted invoices with their live bill, if any. {@code view}: TO_PREPARE, PREPARED, GENERATED or ALL. */
    String WORK = """
            \sfrom sales_invoice i left join party p on p.id = i.party_id and p.tenant_id = i.tenant_id
              left join eway_bill b on b.tenant_id = i.tenant_id and b.invoice_id = i.id and b.status <> 'CANCELLED'
             where i.tenant_id = :tenantId and i.status = 'POSTED'
               and case :view when 'TO_PREPARE' then i.grand_total > :threshold and b.id is null
                              when 'ALL' then i.grand_total > :threshold or b.id is not null else b.status = :view end
               and i.doc_date between :from and :to
               and (lower(i.doc_no) like :pattern escape '!' or lower(coalesce(i.customer_name, p.name, '')) like :pattern escape '!')\s""";

    @Query(nativeQuery = true, countQuery = "select count(*)" + WORK, value = """
            select i.id as "invoiceId", i.doc_no as "docNo", i.doc_date as "docDate", coalesce(i.customer_name, p.name) as "customerName",
                   coalesce(i.customer_gstin, p.gstin) as "buyerGstin", i.grand_total as value, b.id as "billId", b.status,
                   b.ewb_no as "ewbNo", b.valid_until as "validUntil", coalesce(b.version, 0) as version""" + WORK
            + "order by i.doc_date desc, i.doc_no desc")
    Page<Work> findWork(@Param("tenantId") UUID tenantId, @Param("view") String view, @Param("threshold") BigDecimal threshold,
            @Param("pattern") String pattern, @Param("from") LocalDate from, @Param("to") LocalDate to, Pageable at);

    @Query("""
            select b from EwayBill b where b.tenantId = :tenantId and b.status = CANCELLED and b.docDate between :from and :to
               and (lower(b.docNo) like :pattern escape '!' or lower(coalesce(b.customerName, '')) like :pattern escape '!')
             order by b.updatedAt desc""")
    Page<EwayBill> findCancelled(@Param("tenantId") UUID tenantId, @Param("pattern") String pattern, @Param("from") LocalDate from,
            @Param("to") LocalDate to, Pageable at);

    @Query(nativeQuery = true, value = """
            select count(*) filter (where b.id is null and i.grand_total > :threshold) as "toPrepare",
                   count(*) filter (where b.status = 'PREPARED') as prepared, count(*) filter (where b.status = 'GENERATED') as generated,
                   (select count(*) from eway_bill c where c.tenant_id = :tenantId and c.status = 'CANCELLED') as cancelled
              from sales_invoice i
              left join eway_bill b on b.tenant_id = i.tenant_id and b.invoice_id = i.id and b.status <> 'CANCELLED'
             where i.tenant_id = :tenantId and i.status = 'POSTED'""")
    Counts countWork(@Param("tenantId") UUID tenantId, @Param("threshold") BigDecimal threshold);

    /** The limit in force on a date: the latest row not after it. */
    @Query(nativeQuery = true, value = "select amount from eway_threshold where effective_from <= :on order by effective_from desc limit 1")
    BigDecimal findThreshold(@Param("on") LocalDate on);

    Optional<EwayBill> findByTenantIdAndId(UUID tenantId, UUID id);

    /** Holds the bill until the transaction ends, so two changes can't interleave. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from EwayBill b where b.tenantId = :tenantId and b.id = :id")
    Optional<EwayBill> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    List<EwayBill> findByTenantIdAndIdInOrderByDocDateAscDocNoAsc(UUID tenantId, Collection<UUID> ids);

    boolean existsByTenantIdAndInvoiceIdAndStatusNot(UUID tenantId, UUID invoiceId, EwayBillStatus status);

    boolean existsByTenantIdAndEwbNoAndStatusNotAndIdNot(UUID tenantId, String ewbNo, EwayBillStatus status, UUID id);

    /** Lets one request with this key at a time go on, until its transaction ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    int lockKey(@Param("key") String key);

    @Query(nativeQuery = true, value = """
            select l.item_name as "itemName", coalesce(i.hsn_code, '') as hsn, l.qty, l.taxable, l.gst_rate as "gstRate", l.igst
              from sales_line l join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
             where l.tenant_id = :tenantId and l.invoice_id = :invoiceId order by l.line_no""")
    List<InvoiceLine> findInvoiceLines(@Param("tenantId") UUID tenantId, @Param("invoiceId") UUID invoiceId);

    @Query(nativeQuery = true, value = """
            select taxable_total as taxable, cgst_total as cgst, sgst_total as sgst, igst_total as igst, cess_total as cess,
                   grand_total as grand
              from sales_invoice where tenant_id = :tenantId and id = :invoiceId""")
    Optional<InvoiceTotals> findInvoiceTotals(@Param("tenantId") UUID tenantId, @Param("invoiceId") UUID invoiceId);
}
