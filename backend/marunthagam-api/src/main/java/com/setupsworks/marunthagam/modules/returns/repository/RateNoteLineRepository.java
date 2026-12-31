package com.setupsworks.marunthagam.modules.returns.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.domain.RateNoteLine;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * The GST lines of rate notes, and what a rate note needs of both sides at once: the list of credit and debit notes
 * together, and the GST rates of the invoices (the tables of sales and purchase). Every query names the tenant.
 */
public interface RateNoteLineRepository extends JpaRepository<RateNoteLine, UUID> {

    /** A row of the list, from either side. */
    interface NoteRow {
        UUID getId();

        String getSide();

        String getDocNo();

        LocalDate getDocDate();

        UUID getPartyId();

        String getPartyName();

        UUID getInvoiceId();

        String getInvoiceNo();

        BigDecimal getTaxable();

        BigDecimal getTax();

        BigDecimal getGrandTotal();

        String getSettleMode();

        String getNotes();

        String getStatus();

        String getCancelReason();

        long getVersion();
    }

    /** The value at one GST rate. */
    interface RateValue {
        BigDecimal getGstRate();

        BigDecimal getTaxable();
    }

    /** The value of an invoice at one GST rate, and its IGST: above 0 on an inter-state invoice. */
    interface BilledRate extends RateValue {
        BigDecimal getIgst();
    }

    String FILTERED = """
             from (
            select n.id as id, 'SALE' as side, n.credit_note_no as "docNo", n.note_date as "docDate", n.party_id as "partyId",
                   coalesce(n.customer_name, p.name) as "partyName", n.sales_invoice_id as "invoiceId", i.doc_no as "invoiceNo",
                   n.taxable_total as taxable, n.cgst_total + n.sgst_total + n.igst_total as tax,
                   n.grand_total as "grandTotal", n.settle_mode as "settleMode", n.notes as notes,
                   n.status as status, n.cancel_reason as "cancelReason", n.version as version
              from sales_credit_note n
              left join party p on p.id = n.party_id and p.tenant_id = n.tenant_id
              left join sales_invoice i on i.id = n.sales_invoice_id and i.tenant_id = n.tenant_id
             where n.tenant_id = :tenantId and n.rate_difference
             union all
            select n.id as id, 'PURCHASE' as side, n.doc_no as "docNo", n.doc_date as "docDate", n.party_id as "partyId",
                   p.name as "partyName", n.purchase_invoice_id as "invoiceId", i.doc_no as "invoiceNo",
                   n.taxable_total as taxable, n.cgst_total + n.sgst_total + n.igst_total as tax,
                   n.grand_total as "grandTotal", cast(null as varchar) as "settleMode", n.notes as notes,
                   n.status as status, n.cancel_reason as "cancelReason", n.version as version
              from purchase_debit_note n
              join party p on p.id = n.party_id and p.tenant_id = n.tenant_id
              left join purchase_invoice i on i.id = n.purchase_invoice_id and i.tenant_id = n.tenant_id
             where n.tenant_id = :tenantId and n.rate_difference
            ) x
             where (:side = 'ALL' or x.side = :side) and (:status = 'ALL' or x.status = :status)
               and x."docDate" between :from and :to
               and (lower(x."docNo") like :contains escape '!' or lower(coalesce(x."partyName", '')) like :contains escape '!'
                    or lower(coalesce(x."invoiceNo", '')) like :contains escape '!')""";

    /** Both kinds together, newest first. "ALL", "%" and the widest dates switch a filter off. */
    @Query(nativeQuery = true, value = "select x.*" + FILTERED + " order by x.\"docDate\" desc, x.\"docNo\" desc",
            countQuery = "select count(*)" + FILTERED)
    Page<NoteRow> findNotes(@Param("tenantId") UUID tenantId, @Param("side") String side, @Param("status") String status,
            @Param("contains") String contains, @Param("from") LocalDate from, @Param("to") LocalDate to,
            Pageable pageable);

    List<RateNoteLine> findByTenantIdAndCreditNoteIdOrderByLineNo(UUID tenantId, UUID noteId);

    List<RateNoteLine> findByTenantIdAndDebitNoteIdOrderByLineNo(UUID tenantId, UUID noteId);

    @Query(nativeQuery = true, value = """
            select gst_rate as "gstRate", sum(taxable) as taxable, sum(igst) as igst from sales_line
             where tenant_id = :tenantId and invoice_id = :invoiceId group by gst_rate order by gst_rate""")
    List<BilledRate> soldRates(@Param("tenantId") UUID tenantId, @Param("invoiceId") UUID invoiceId);

    @Query(nativeQuery = true, value = """
            select gst_rate as "gstRate", sum(taxable) as taxable, sum(igst) as igst from purchase_line
             where tenant_id = :tenantId and invoice_id = :invoiceId group by gst_rate order by gst_rate""")
    List<BilledRate> boughtRates(@Param("tenantId") UUID tenantId, @Param("invoiceId") UUID invoiceId);

    /** What the live rate notes of a sales invoice already took, per GST rate. */
    @Query("""
            select l.gstRate as gstRate, sum(l.taxable) as taxable from RateNoteLine l
             where l.tenantId = :tenantId and l.creditNote.bill.id = :invoiceId
               and l.creditNote.status = SalesCreditNoteStatus.POSTED
             group by l.gstRate""")
    List<RateValue> creditedRates(@Param("tenantId") UUID tenantId, @Param("invoiceId") UUID invoiceId);

    /** What the live rate notes of a purchase already took, per GST rate. */
    @Query("""
            select l.gstRate as gstRate, sum(l.taxable) as taxable from RateNoteLine l
             where l.tenantId = :tenantId and l.debitNote.bill.id = :invoiceId
               and l.debitNote.status = DebitNoteStatus.POSTED
             group by l.gstRate""")
    List<RateValue> debitedRates(@Param("tenantId") UUID tenantId, @Param("invoiceId") UUID invoiceId);

    /** One transaction at a time per key, until it ends. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);
}
