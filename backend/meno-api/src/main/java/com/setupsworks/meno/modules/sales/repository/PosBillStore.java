package com.setupsworks.meno.modules.sales.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.meno.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Writes a posted counter bill. There is no update: a posted bill is immutable. */
@Repository
public class PosBillStore {

    public record Posted(UUID id, UUID branchId, String docNo, LocalDate docDate, BigDecimal grandTotal,
            BigDecimal tendered, BigDecimal changeDue, String paymentLabel) {
    }

    public record Header(UUID id, UUID branchId, UUID companyId, UUID fyId, String docNo, LocalDate docDate,
            UUID partyId, String customerName, String paymentLabel, UUID prescriptionId, BigDecimal gross,
            BigDecimal discount, BigDecimal billDiscount, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst,
            BigDecimal igst, BigDecimal cess, BigDecimal roundOff, BigDecimal grandTotal, BigDecimal tendered,
            BigDecimal changeDue, UUID idempotencyKey, String walkInMobile, Integer walkInAge,
            String walkInGender, String walkInAddress) {
    }

    public record Line(UUID id, int lineNo, UUID itemId, String itemName, UUID batchId, String batchNo,
            LocalDate expiryDate, BigDecimal qty, BigDecimal looseQty, BigDecimal mrp, BigDecimal rate,
            BigDecimal discountPct, BigDecimal discount, BigDecimal billDiscount, BigDecimal gstRate,
            BigDecimal cessRate, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst,
            BigDecimal cess, BigDecimal total, String hsn, String manufacturer, String packLabel, String schedule,
            String fefoOverrideReason) {
    }

    public record Payment(String tender, BigDecimal amount, String reference) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    PosBillStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<UUID> companyOf(UUID tenantId, UUID branchId) {
        return jdbc.query("select company_id from branch where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", branchId),
                (rs, n) -> rs.getObject("company_id", UUID.class)).stream().findFirst();
    }

    public Optional<Posted> findByKey(UUID tenantId, UUID idempotencyKey) {
        return jdbc.query("""
                select id, branch_id, doc_no, doc_date, grand_total, tendered_total, change_due, payment_mode_label
                  from sales_invoice where tenant_id = :tenantId and idempotency_key = :key""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("key", idempotencyKey),
                (rs, n) -> new Posted(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                        rs.getString("doc_no"), rs.getObject("doc_date", LocalDate.class),
                        rs.getBigDecimal("grand_total"), rs.getBigDecimal("tendered_total"),
                        rs.getBigDecimal("change_due"), rs.getString("payment_mode_label"))).stream().findFirst();
    }

    /** What the customer still owes on credit bills, for the credit-limit check (PTY-07). */
    public BigDecimal creditOwed(UUID tenantId, UUID customerId) {
        return jdbc.queryForObject("""
                select coalesce(sum(p.amount), 0) from sales_payment p
                  join sales_invoice i on i.id = p.invoice_id and i.tenant_id = p.tenant_id
                 where p.tenant_id = :tenantId and i.party_id = :party and i.status = 'POSTED'
                   and p.tender = 'CREDIT'""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("party", customerId), BigDecimal.class);
    }

    public void insert(UUID tenantId, Header h, List<Line> lines, List<Payment> payments, UUID userId, Instant at) {
        Timestamp now = Timestamp.from(at);
        jdbc.update("""
                insert into sales_invoice (id, tenant_id, branch_id, company_id, fy_id, doc_no, doc_date, sale_type,
                       party_id, customer_name, payment_mode_label, status, gross_total, discount_total,
                       bill_discount_total, taxable_total, cgst_total, sgst_total, igst_total, cess_total, round_off,
                       grand_total, tendered_total, change_due, prescription_id, idempotency_key, posted_at,
                       created_at, created_by, updated_at, updated_by, walkin_mobile, walkin_age, walkin_gender,
                       walkin_address, walkin_consent_at)
                values (:id, :tenantId, :branch, :company, :fy, :docNo, :docDate, 'RETAIL', :party, :customer,
                       :label, 'POSTED', :gross, :discount, :billDiscount, :taxable, :cgst, :sgst, :igst, :cess,
                       :roundOff, :grand, :tendered, :change, :rx, :key, :now, :now, :by, :now, :by, :mobile, :age, :gender,
                       :address, :consented)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", h.id()).addValue("branch", h.branchId())
                        .addValue("company", h.companyId()).addValue("fy", h.fyId()).addValue("docNo", h.docNo())
                        .addValue("docDate", h.docDate()).addValue("party", h.partyId(), Types.OTHER)
                        .addValue("customer", h.customerName(), Types.VARCHAR)
                        .addValue("label", h.paymentLabel()).addValue("gross", h.gross())
                        .addValue("discount", h.discount()).addValue("billDiscount", h.billDiscount())
                        .addValue("taxable", h.taxable()).addValue("cgst", h.cgst()).addValue("sgst", h.sgst())
                        .addValue("igst", h.igst()).addValue("cess", h.cess()).addValue("roundOff", h.roundOff())
                        .addValue("grand", h.grandTotal()).addValue("tendered", h.tendered())
                        .addValue("change", h.changeDue()).addValue("rx", h.prescriptionId(), Types.OTHER)
                        .addValue("key", h.idempotencyKey(), Types.OTHER).addValue("now", now)
                        .addValue("by", userId, Types.OTHER).addValue("mobile", h.walkInMobile(), Types.VARCHAR)
                        .addValue("age", h.walkInAge(), Types.SMALLINT).addValue("gender", h.walkInGender(), Types.VARCHAR)
                        .addValue("address", h.walkInAddress(), Types.VARCHAR)
                        .addValue("consented", h.walkInMobile() == null ? null : now, Types.TIMESTAMP));
        for (Line l : lines) {
            jdbc.update("""
                    insert into sales_line (id, tenant_id, branch_id, invoice_id, line_no, item_id, item_name,
                           batch_id, batch_no, expiry_date, qty, loose_qty, mrp, rate, discount_pct, discount,
                           bill_discount, gst_rate, cess_rate, taxable, cgst, sgst, igst, cess, line_total,
                           hsn_code, manufacturer_name, pack_label, schedule_code, fefo_override_reason,
                           created_at, created_by, updated_at, updated_by)
                    values (:id, :tenantId, :branch, :invoice, :no, :item, :name, :batch, :batchNo, :expiry, :qty,
                           :loose, :mrp, :rate, :pct, :discount, :billDiscount, :gstRate, :cessRate, :taxable,
                           :cgst, :sgst, :igst, :cess, :total, :hsn, :maker, :pack, :schedule, :fefo, :now, :by,
                           :now, :by)""",
                    new MapSqlParameterSource("tenantId", tenantId).addValue("id", l.id())
                            .addValue("branch", h.branchId()).addValue("invoice", h.id()).addValue("no", l.lineNo())
                            .addValue("item", l.itemId()).addValue("name", l.itemName())
                            .addValue("batch", l.batchId()).addValue("batchNo", l.batchNo())
                            .addValue("expiry", l.expiryDate()).addValue("qty", l.qty())
                            .addValue("loose", l.looseQty(), Types.NUMERIC).addValue("mrp", l.mrp())
                            .addValue("rate", l.rate()).addValue("pct", l.discountPct())
                            .addValue("discount", l.discount()).addValue("billDiscount", l.billDiscount())
                            .addValue("gstRate", l.gstRate()).addValue("cessRate", l.cessRate())
                            .addValue("taxable", l.taxable()).addValue("cgst", l.cgst()).addValue("sgst", l.sgst())
                            .addValue("igst", l.igst()).addValue("cess", l.cess()).addValue("total", l.total())
                            .addValue("hsn", l.hsn(), Types.VARCHAR)
                            .addValue("maker", l.manufacturer(), Types.VARCHAR)
                            .addValue("pack", l.packLabel(), Types.VARCHAR)
                            .addValue("schedule", l.schedule(), Types.VARCHAR)
                            .addValue("fefo", l.fefoOverrideReason(), Types.VARCHAR).addValue("now", now)
                            .addValue("by", userId, Types.OTHER));
        }
        int no = 1;
        for (Payment p : payments) {
            jdbc.update("""
                    insert into sales_payment (id, tenant_id, branch_id, invoice_id, line_no, tender, amount,
                           reference, created_at, created_by, updated_at, updated_by)
                    values (:id, :tenantId, :branch, :invoice, :no, :tender, :amount, :reference, :now, :by, :now,
                           :by)""",
                    new MapSqlParameterSource("tenantId", tenantId).addValue("id", Uuids.v7())
                            .addValue("branch", h.branchId()).addValue("invoice", h.id()).addValue("no", no++)
                            .addValue("tender", p.tender()).addValue("amount", p.amount())
                            .addValue("reference", p.reference(), Types.VARCHAR).addValue("now", now)
                            .addValue("by", userId, Types.OTHER));
        }
    }

    /** A line of an earlier bill: what was sold and at what price. {@code looseQty} is set when it was sold loose. */
    public record Sold(UUID itemId, String itemName, BigDecimal qty, BigDecimal looseQty, BigDecimal rate,
            BigDecimal discountPct, String docNo, LocalDate docDate) {
    }

    private static final String SOLD = """
            l.item_id, l.item_name, l.qty, l.loose_qty, l.rate, l.discount_pct, s.doc_no, s.doc_date
              from sales_invoice s
              join sales_line l on l.tenant_id = s.tenant_id and l.invoice_id = s.id
             where s.tenant_id = :tenantId and s.party_id = :party and s.status = 'POSTED'
            """;

    /** The customer's most recent posted bill, line by line; empty when they have none. */
    public List<Sold> lastBill(UUID tenantId, UUID partyId) {
        return jdbc.query("select " + SOLD + """
                   and s.id = (select id from sales_invoice where tenant_id = :tenantId and party_id = :party
                                and status = 'POSTED' order by posted_at desc, id desc limit 1)
                 order by l.line_no""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("party", partyId), PosBillStore::sold);
    }

    /** MKT-05: for each of the medicines, the price and discount this customer last paid. */
    public List<Sold> lastRates(UUID tenantId, UUID partyId, List<UUID> itemIds) {
        return jdbc.query("select distinct on (l.item_id) " + SOLD + """
                   and l.item_id in (:items)
                 order by l.item_id, s.posted_at desc, s.id desc""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("party", partyId).addValue("items", itemIds),
                PosBillStore::sold);
    }

    private static Sold sold(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new Sold(rs.getObject("item_id", UUID.class), rs.getString("item_name"), rs.getBigDecimal("qty"),
                rs.getBigDecimal("loose_qty"), rs.getBigDecimal("rate"), rs.getBigDecimal("discount_pct"),
                rs.getString("doc_no"), rs.getObject("doc_date", LocalDate.class));
    }
}
