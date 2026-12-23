package com.setupsworks.meno.modules.returns.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** What posting a return reads and writes: the lines with what they came from, the note and the posted flag. */
@Repository
public class ReturnPostingStore {

    /** A sales return line with the sold line it gives back and the batch's expiry. */
    public record SaleLine(UUID id, UUID batchId, String itemName, BigDecimal qty, String restockState,
            String inspectionResult, LocalDate expiry, BigDecimal soldQty, BigDecimal soldTaxable,
            BigDecimal soldCgst, BigDecimal soldSgst, BigDecimal soldIgst, BigDecimal soldCess,
            BigDecimal soldTotal) {
    }

    public record SaleHeader(UUID branchId, UUID invoiceId, LocalDate invoiceDate, UUID partyId, String customerName,
            String customerGstin) {
    }

    /** A purchase return line as drafted: the batch, how much and the price the supplier takes it back at. */
    public record DraftPurchaseLine(UUID id, UUID batchId, BigDecimal qty, BigDecimal rate) {
    }

    /** What one posted purchase invoice billed of one batch, less what posted returns already sent back. */
    public record Billed(UUID invoiceId, LocalDate invoiceDate, BigDecimal billedQty, BigDecimal returnedQty,
            BigDecimal taxable, BigDecimal gstRate, boolean interState) {
    }

    public record Amounts(BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal cess,
            BigDecimal roundOff, BigDecimal grand) {
    }

    public record Note(UUID id, UUID tenantId, UUID branchId, UUID fyId, String docNo, LocalDate date, UUID partyId,
            String customerName, String customerGstin, UUID returnId, UUID invoiceId, String settleMode,
            boolean gstAdjusted, String notes, Amounts amounts, UUID key, UUID userId, Instant now) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ReturnPostingStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<SaleHeader> saleHeader(UUID tenantId, UUID returnId) {
        return jdbc.query("""
                select r.branch_id, r.sales_invoice_id, i.doc_date, r.party_id,
                       coalesce(r.customer_name, p.name) as customer_name, i.customer_gstin
                  from sales_return r
                  join sales_invoice i on i.id = r.sales_invoice_id and i.tenant_id = r.tenant_id
                  left join party p on p.id = r.party_id and p.tenant_id = r.tenant_id
                 where r.tenant_id = :tenantId and r.id = :id""",
                t(tenantId).addValue("id", returnId),
                (rs, n) -> new SaleHeader(rs.getObject("branch_id", UUID.class),
                        rs.getObject("sales_invoice_id", UUID.class), rs.getObject("doc_date", LocalDate.class),
                        rs.getObject("party_id", UUID.class), rs.getString("customer_name"),
                        rs.getString("customer_gstin"))).stream().findFirst();
    }

    public List<SaleLine> saleLines(UUID tenantId, UUID returnId) {
        return jdbc.query("""
                select l.id, l.batch_id, l.item_name, l.qty, l.restock_state, l.inspection_result, b.expiry_date,
                       s.qty as sold_qty, s.taxable, s.cgst, s.sgst, s.igst, s.cess, s.line_total
                  from sales_return_line l
                  join sales_line s on s.id = l.sales_line_id and s.tenant_id = l.tenant_id
                  left join batch b on b.id = l.batch_id and b.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and l.return_id = :id order by l.line_no""",
                t(tenantId).addValue("id", returnId),
                (rs, n) -> new SaleLine(rs.getObject("id", UUID.class), rs.getObject("batch_id", UUID.class),
                        rs.getString("item_name"), rs.getBigDecimal("qty"), rs.getString("restock_state"),
                        rs.getString("inspection_result"), rs.getObject("expiry_date", LocalDate.class),
                        rs.getBigDecimal("sold_qty"), rs.getBigDecimal("taxable"), rs.getBigDecimal("cgst"),
                        rs.getBigDecimal("sgst"), rs.getBigDecimal("igst"), rs.getBigDecimal("cess"),
                        rs.getBigDecimal("line_total")));
    }

    public void saleLineAmounts(UUID tenantId, UUID lineId, Amounts a, UUID userId, Instant now) {
        jdbc.update("""
                update sales_return_line set taxable = :taxable, cgst = :cgst, sgst = :sgst, igst = :igst,
                       cess = :cess, line_total = :grand, updated_at = :now, updated_by = :u, version = version + 1
                 where tenant_id = :tenantId and id = :id""", amounts(t(tenantId), a).addValue("id", lineId)
                .addValue("u", userId, Types.OTHER).addValue("now", Timestamp.from(now)));
    }

    public void markSaleReturnPosted(UUID tenantId, UUID id, Amounts a, UUID userId, Instant now) {
        jdbc.update("""
                update sales_return set status = 'POSTED', posted_at = :now, taxable_total = :taxable,
                       cgst_total = :cgst, sgst_total = :sgst, igst_total = :igst, cess_total = :cess,
                       round_off = :round, grand_total = :grand, updated_at = :now, updated_by = :u,
                       version = version + 1
                 where tenant_id = :tenantId and id = :id and status = 'DRAFT'""", amounts(t(tenantId), a)
                .addValue("id", id).addValue("u", userId, Types.OTHER).addValue("now", Timestamp.from(now)));
    }

    public void insertCreditNote(Note n) {
        jdbc.update("""
                insert into sales_credit_note (id, tenant_id, branch_id, fy_id, credit_note_no, note_date, party_id,
                       customer_name, customer_gstin, sales_return_id, sales_invoice_id, settle_mode, gst_adjusted,
                       notes, status, taxable_total, cgst_total, sgst_total, igst_total, cess_total, round_off,
                       grand_total, idempotency_key, posted_at, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branch, :fy, :no, :date, :party, :name, :gstin, :return, :invoice, :settle,
                       :adjusted, :notes, 'POSTED', :taxable, :cgst, :sgst, :igst, :cess, :round, :grand, :key, :now,
                       :now, :u, :now, :u)""", note(n).addValue("settle", n.settleMode())
                .addValue("adjusted", n.gstAdjusted()).addValue("name", n.customerName())
                .addValue("gstin", n.customerGstin()));
    }

    public void insertDebitNote(Note n) {
        jdbc.update("""
                insert into purchase_debit_note (id, tenant_id, branch_id, fy_id, doc_no, doc_date, party_id,
                       return_id, purchase_invoice_id, notes, status, taxable_total, cgst_total, sgst_total,
                       igst_total, cess_total, round_off, grand_total, idempotency_key, posted_at, created_at,
                       created_by, updated_at, updated_by)
                values (:id, :tenantId, :branch, :fy, :no, :date, :party, :return, :invoice, :notes, 'POSTED',
                       :taxable, :cgst, :sgst, :igst, :cess, :round, :grand, :key, :now, :now, :u, :now, :u)""",
                note(n));
    }

    /** The key of the note a posted return raised, so a repeated post is answered and not refused. */
    public boolean saleReturnPostedWithKey(UUID tenantId, UUID returnId, UUID key) {
        return !jdbc.queryForList("select id from sales_credit_note where tenant_id = :tenantId "
                + "and sales_return_id = :id and idempotency_key = :k", t(tenantId).addValue("id", returnId)
                .addValue("k", key), UUID.class).isEmpty();
    }

    public boolean purchaseReturnPostedWithKey(UUID tenantId, UUID returnId, UUID key) {
        return !jdbc.queryForList("select id from purchase_debit_note where tenant_id = :tenantId "
                + "and return_id = :id and idempotency_key = :k", t(tenantId).addValue("id", returnId)
                .addValue("k", key), UUID.class).isEmpty();
    }

    public List<DraftPurchaseLine> purchaseLines(UUID tenantId, UUID returnId) {
        return jdbc.query("select id, batch_id, qty, rate from purchase_return_line "
                + "where tenant_id = :tenantId and return_id = :id order by line_no", t(tenantId).addValue("id", returnId),
                (rs, n) -> new DraftPurchaseLine(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                        rs.getBigDecimal(3), rs.getBigDecimal(4)));
    }

    /**
     * The posted invoices of this supplier and branch that billed the batch, newest first. Locks them, so two returns
     * of one invoice are checked one after the other.
     */
    public List<Billed> billed(UUID tenantId, UUID branchId, UUID supplierId, UUID batchId) {
        MapSqlParameterSource p = t(tenantId).addValue("branch", branchId).addValue("party", supplierId)
                .addValue("batch", batchId);
        jdbc.queryForList("""
                select id from purchase_invoice
                 where tenant_id = :tenantId and branch_id = :branch and party_id = :party and status = 'POSTED'
                   and id in (select invoice_id from purchase_line where tenant_id = :tenantId and batch_id = :batch)
                 order by id for update""", p, UUID.class);
        return jdbc.query("""
                select i.id, i.doc_date, sum(l.qty) as billed, sum(l.taxable) as taxable, max(l.gst_rate) as gst_rate,
                       sum(l.igst) > 0 as inter,
                       (select coalesce(sum(x.qty), 0) from purchase_return_line x
                          join purchase_return r on r.id = x.return_id and r.tenant_id = x.tenant_id
                         where x.tenant_id = i.tenant_id and r.invoice_id = i.id and x.batch_id = :batch
                           and r.status = 'POSTED') as returned
                  from purchase_invoice i
                  join purchase_line l on l.invoice_id = i.id and l.tenant_id = i.tenant_id and l.batch_id = :batch
                 where i.tenant_id = :tenantId and i.branch_id = :branch and i.party_id = :party
                   and i.status = 'POSTED'
                 group by i.id, i.tenant_id, i.doc_date
                 order by i.doc_date desc, i.id desc""", p,
                (rs, n) -> new Billed(rs.getObject("id", UUID.class), rs.getObject("doc_date", LocalDate.class),
                        rs.getBigDecimal("billed"), rs.getBigDecimal("returned"), rs.getBigDecimal("taxable"),
                        rs.getBigDecimal("gst_rate"), rs.getBoolean("inter")));
    }

    public void purchaseLineAmounts(UUID tenantId, UUID lineId, BigDecimal gstRate, Amounts a, UUID userId,
            Instant now) {
        jdbc.update("""
                update purchase_return_line set taxable = :taxable, gst_rate = :rate, cgst = :cgst, sgst = :sgst,
                       igst = :igst, line_total = :grand, updated_at = :now, updated_by = :u, version = version + 1
                 where tenant_id = :tenantId and id = :id""", amounts(t(tenantId), a).addValue("id", lineId)
                .addValue("rate", gstRate).addValue("u", userId, Types.OTHER).addValue("now", Timestamp.from(now)));
    }

    public void markPurchaseReturnPosted(UUID tenantId, UUID id, UUID invoiceId, Amounts a, UUID userId,
            Instant now) {
        jdbc.update("""
                update purchase_return set status = 'POSTED', posted_at = :now, invoice_id = :invoice,
                       taxable_total = :taxable, cgst_total = :cgst, sgst_total = :sgst, igst_total = :igst,
                       cess_total = :cess, round_off = :round, grand_total = :grand, updated_at = :now,
                       updated_by = :u, version = version + 1
                 where tenant_id = :tenantId and id = :id and status = 'DRAFT'""", amounts(t(tenantId), a)
                .addValue("id", id).addValue("invoice", invoiceId).addValue("u", userId, Types.OTHER)
                .addValue("now", Timestamp.from(now)));
    }

    private static MapSqlParameterSource note(Note n) {
        return amounts(t(n.tenantId()), n.amounts()).addValue("id", n.id()).addValue("branch", n.branchId())
                .addValue("fy", n.fyId()).addValue("no", n.docNo()).addValue("date", Date.valueOf(n.date()))
                .addValue("party", n.partyId(), Types.OTHER).addValue("return", n.returnId())
                .addValue("invoice", n.invoiceId(), Types.OTHER).addValue("notes", n.notes())
                .addValue("key", n.key(), Types.OTHER).addValue("u", n.userId(), Types.OTHER)
                .addValue("now", Timestamp.from(n.now()));
    }

    private static MapSqlParameterSource amounts(MapSqlParameterSource p, Amounts a) {
        return p.addValue("taxable", a.taxable()).addValue("cgst", a.cgst()).addValue("sgst", a.sgst())
                .addValue("igst", a.igst()).addValue("cess", a.cess()).addValue("round", a.roundOff())
                .addValue("grand", a.grand());
    }

    private static MapSqlParameterSource t(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }
}
