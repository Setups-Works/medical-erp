package com.setupsworks.marunthagam.modules.returns.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Reads and writes of posting a return and raising its note. Bound parameters, tenant filter plus RLS. */
@Repository
public class ReturnPostStore {

    /** A purchase return line with what the supplier charged for its batch; {@code gstRate} null when never bought. */
    public record PurchaseLine(UUID id, UUID batchId, String itemName, BigDecimal qty, BigDecimal taxable,
            BigDecimal gstRate, boolean interState, boolean taxed) {
    }

    /** A sales return line with its share of the sold line's cess. */
    public record SaleLine(UUID id, UUID batchId, String itemName, BigDecimal qty, String restockState,
            BigDecimal cess) {
    }

    public record Invoice(String status, LocalDate docDate, UUID partyId, String customerName, String gstin) {
    }

    public record Note(UUID tenantId, UUID branchId, UUID fyId, String docNo, LocalDate date, UUID partyId,
            UUID returnId, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal cess,
            BigDecimal roundOff, BigDecimal grandTotal, UUID key, UUID userId, Instant now) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ReturnPostStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<PurchaseLine> purchaseLines(UUID tenantId, UUID returnId, UUID supplierId) {
        return jdbc.query("""
                select l.id, l.batch_id, i.name as item_name, l.qty, l.taxable, bought.gst_rate,
                       coalesce(bought.igst, 0) > 0 as inter_state,
                       coalesce(bought.cgst + bought.sgst + bought.igst, 0) > 0 as taxed
                  from purchase_return_line l
                  join item i on i.id = l.item_id
                  left join lateral (
                       select pl.gst_rate, pl.cgst, pl.sgst, pl.igst
                         from purchase_line pl
                         join purchase_invoice pi on pi.id = pl.invoice_id and pi.tenant_id = pl.tenant_id
                        where pl.tenant_id = l.tenant_id and pl.batch_id = l.batch_id
                          and pi.party_id = :supplier and pi.status = 'POSTED'
                        order by pi.posted_at desc
                        limit 1) bought on true
                 where l.tenant_id = :tenantId and l.return_id = :id order by l.line_no""",
                p(tenantId, returnId).addValue("supplier", supplierId),
                (rs, n) -> new PurchaseLine(rs.getObject("id", UUID.class), rs.getObject("batch_id", UUID.class),
                        rs.getString("item_name"), rs.getBigDecimal("qty"), rs.getBigDecimal("taxable"),
                        rs.getBigDecimal("gst_rate"), rs.getBoolean("inter_state"), rs.getBoolean("taxed")));
    }

    public void setPurchaseLineTax(UUID tenantId, UUID lineId, BigDecimal gstRate, BigDecimal cgst, BigDecimal sgst,
            BigDecimal igst, BigDecimal total, UUID userId, Instant now) {
        jdbc.update("""
                update purchase_return_line set gst_rate = :rate, cgst = :c, sgst = :s, igst = :i, line_total = :total,
                       updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                p(tenantId, lineId).addValue("rate", gstRate).addValue("c", cgst).addValue("s", sgst)
                        .addValue("i", igst).addValue("total", total).addValue("now", Timestamp.from(now))
                        .addValue("by", userId, Types.OTHER));
    }

    public void markPurchaseReturnPosted(UUID tenantId, UUID id, BigDecimal cgst, BigDecimal sgst, BigDecimal igst,
            BigDecimal grandTotal, UUID userId, Instant now) {
        jdbc.update("""
                update purchase_return set status = 'POSTED', posted_at = :now, cgst_total = :c, sgst_total = :s,
                       igst_total = :i, grand_total = :g, updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :id and status = 'DRAFT'""",
                p(tenantId, id).addValue("c", cgst).addValue("s", sgst).addValue("i", igst).addValue("g", grandTotal)
                        .addValue("now", Timestamp.from(now)).addValue("by", userId, Types.OTHER));
    }

    public UUID insertDebitNote(Note n) {
        MapSqlParameterSource p = note(n);
        jdbc.update("""
                insert into purchase_debit_note (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id, return_id,
                       status, taxable_total, cgst_total, sgst_total, igst_total, round_off, grand_total,
                       idempotency_key, posted_at, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branch, :fy, :no, :date, :party, :returnId, 'POSTED', :tx, :c, :s, :i, :round,
                        :g, :key, :now, :now, :by, :now, :by)""", p);
        return (UUID) p.getValue("id");
    }

    public Optional<UUID> debitNoteKey(UUID tenantId, UUID returnId) {
        return jdbc.queryForList("""
                select idempotency_key from purchase_debit_note
                 where tenant_id = :tenantId and return_id = :id and idempotency_key is not null""",
                p(tenantId, returnId), UUID.class).stream().findFirst();
    }

    public List<SaleLine> saleLines(UUID tenantId, UUID returnId) {
        return jdbc.query("""
                select l.id, l.batch_id, l.item_name, l.qty, l.restock_state,
                       coalesce(round(sl.cess * l.qty / nullif(sl.qty, 0), 4), 0) as cess
                  from sales_return_line l
                  left join sales_line sl on sl.id = l.sales_line_id and sl.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and l.return_id = :id order by l.line_no""", p(tenantId, returnId),
                (rs, n) -> new SaleLine(rs.getObject("id", UUID.class), rs.getObject("batch_id", UUID.class),
                        rs.getString("item_name"), rs.getBigDecimal("qty"), rs.getString("restock_state"),
                        rs.getBigDecimal("cess")));
    }

    /** Locks the invoice, so it can't be cancelled while its return is posted. */
    public Optional<Invoice> invoice(UUID tenantId, UUID invoiceId) {
        return jdbc.query("""
                select status, doc_date, party_id, customer_name, customer_gstin from sales_invoice
                 where tenant_id = :tenantId and id = :id for update""", p(tenantId, invoiceId),
                (rs, n) -> new Invoice(rs.getString("status"), rs.getDate("doc_date").toLocalDate(),
                        rs.getObject("party_id", UUID.class), rs.getString("customer_name"),
                        rs.getString("customer_gstin"))).stream().findFirst();
    }

    public void markSalesReturnPosted(UUID tenantId, UUID id, BigDecimal cess, BigDecimal roundOff, UUID userId,
            Instant now) {
        jdbc.update("""
                update sales_return set status = 'POSTED', posted_at = :now, cess_total = :cess, round_off = :round,
                       updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :id and status = 'DRAFT'""",
                p(tenantId, id).addValue("cess", cess).addValue("round", roundOff)
                        .addValue("now", Timestamp.from(now)).addValue("by", userId, Types.OTHER));
    }

    public UUID insertCreditNote(Note n, UUID invoiceId, String customerName, String gstin, String settleMode) {
        MapSqlParameterSource p = note(n).addValue("invoice", invoiceId).addValue("name", customerName, Types.VARCHAR)
                .addValue("gstin", gstin, Types.VARCHAR).addValue("settle", settleMode);
        jdbc.update("""
                insert into sales_credit_note (id, tenant_id, branch_id, fy_id, credit_note_no, note_date, party_id,
                       customer_name, customer_gstin, sales_return_id, sales_invoice_id, settle_mode, status,
                       taxable_total, cgst_total, sgst_total, igst_total, cess_total, round_off, grand_total,
                       idempotency_key, posted_at, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branch, :fy, :no, :date, :party, :name, :gstin, :returnId, :invoice, :settle,
                        'POSTED', :tx, :c, :s, :i, :cess, :round, :g, :key, :now, :now, :by, :now, :by)""",
                p);
        return (UUID) p.getValue("id");
    }

    public boolean creditNoteNoUsed(UUID tenantId, UUID branchId, UUID fyId, String number) {
        return !jdbc.queryForList("""
                select 1 from sales_credit_note
                 where tenant_id = :tenantId and branch_id = :branch and fy_id = :fy and credit_note_no = :no""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branch", branchId).addValue("fy", fyId)
                        .addValue("no", number), Integer.class).isEmpty();
    }

    /** The credit note of an exchanged return, whose value waits for the customer's next bill. */
    public Optional<UUID> exchangeNote(UUID tenantId, UUID returnId) {
        return jdbc.queryForList("""
                select id from sales_credit_note
                 where tenant_id = :tenantId and sales_return_id = :id and settle_mode = 'EXCHANGE' and status = 'POSTED'""",
                p(tenantId, returnId), UUID.class).stream().findFirst();
    }

    public Optional<UUID> creditNoteKey(UUID tenantId, UUID returnId) {
        return jdbc.queryForList("""
                select idempotency_key from sales_credit_note
                 where tenant_id = :tenantId and sales_return_id = :id and idempotency_key is not null""",
                p(tenantId, returnId), UUID.class).stream().findFirst();
    }

    private static MapSqlParameterSource p(UUID tenantId, UUID id) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("id", id);
    }

    private static MapSqlParameterSource note(Note n) {
        return new MapSqlParameterSource("tenantId", n.tenantId()).addValue("id", Uuids.v7())
                .addValue("branch", n.branchId()).addValue("fy", n.fyId()).addValue("no", n.docNo())
                .addValue("date", Date.valueOf(n.date())).addValue("party", n.partyId(), Types.OTHER)
                .addValue("returnId", n.returnId()).addValue("tx", n.taxable()).addValue("c", n.cgst())
                .addValue("s", n.sgst()).addValue("i", n.igst()).addValue("cess", n.cess())
                .addValue("round", n.roundOff()).addValue("g", n.grandTotal()).addValue("key", n.key(), Types.OTHER)
                .addValue("by", n.userId(), Types.OTHER).addValue("now", Timestamp.from(n.now()));
    }
}
