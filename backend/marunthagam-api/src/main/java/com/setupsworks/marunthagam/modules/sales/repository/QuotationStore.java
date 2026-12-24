package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Quotations (POS-19). Every statement names the tenant. */
@Repository
public class QuotationStore {

    public record Header(UUID id, UUID branchId, String branchName, UUID fyId, String docNo, LocalDate docDate, LocalDate validUntil, UUID partyId, String customerName, String notes,
            BigDecimal billDiscountPct, String status, BigDecimal subtotal, BigDecimal discount, BigDecimal taxable, BigDecimal tax, BigDecimal roundOff, BigDecimal grandTotal, UUID convertedInvoiceId,
            String convertedDocNo, Instant convertedAt, String cancelReason, UUID idempotencyKey, long version, long lineCount) {
    }

    public record Line(int lineNo, UUID itemId, String itemName, String packLabel, String hsnCode, BigDecimal qty, BigDecimal looseQty, BigDecimal mrp, BigDecimal rate, BigDecimal discountPct,
            BigDecimal gstRate, BigDecimal taxable, BigDecimal tax, BigDecimal total) {
    }

    public record NewHeader(UUID id, UUID tenantId, UUID branchId, UUID fyId, String docNo, LocalDate docDate, LocalDate validUntil, UUID partyId, String customerName, String notes,
            BigDecimal billDiscountPct, BigDecimal subtotal, BigDecimal discount, BigDecimal taxable, BigDecimal tax, BigDecimal roundOff, BigDecimal grandTotal, UUID idempotencyKey, UUID userId, Instant now) {
    }

    /** {@code status} is OPEN, EXPIRED (OPEN past its date), CONVERTED, CANCELLED or null for all. */
    public record Filter(Collection<UUID> branches, String status, String like, LocalDate today) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    QuotationStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final String SELECT = "select q.*, b.name as branch_name, (select count(*) from quotation_line l where l.quotation_id = q.id and l.tenant_id = q.tenant_id) as line_count "
            + "from quotation q join branch b on b.id = q.branch_id and b.tenant_id = q.tenant_id ";

    private static String where(Filter f) {
        StringBuilder w = new StringBuilder(" where q.tenant_id = :t and q.branch_id in (:branches)");
        if (f.status() != null) {
            switch (f.status()) {
                case "OPEN" -> w.append(" and q.status = 'OPEN' and q.valid_until >= :today");
                case "EXPIRED" -> w.append(" and q.status = 'OPEN' and q.valid_until < :today");
                default -> w.append(" and q.status = :status");
            }
        }
        if (f.like() != null) {
            w.append(" and (lower(q.doc_no) like :like escape '\\' or lower(coalesce(q.customer_name, '')) like :like escape '\\')");
        }
        return w.toString();
    }

    private static MapSqlParameterSource params(UUID tenantId, Filter f) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("branches", f.branches().isEmpty() ? List.of(new UUID(0, 0)) : f.branches()).addValue("today", Date.valueOf(f.today()));
        if (f.status() != null && !f.status().equals("OPEN") && !f.status().equals("EXPIRED")) {
            p.addValue("status", f.status());
        }
        if (f.like() != null) {
            p.addValue("like", f.like());
        }
        return p;
    }

    private static Header header(java.sql.ResultSet rs) throws java.sql.SQLException {
        Timestamp conv = rs.getTimestamp("converted_at");
        return new Header(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), rs.getObject("fy_id", UUID.class), rs.getString("doc_no"),
                rs.getDate("doc_date").toLocalDate(), rs.getDate("valid_until").toLocalDate(), rs.getObject("party_id", UUID.class), rs.getString("customer_name"), rs.getString("notes"),
                rs.getBigDecimal("bill_discount_pct"), rs.getString("status"), rs.getBigDecimal("subtotal"), rs.getBigDecimal("discount"), rs.getBigDecimal("taxable"), rs.getBigDecimal("tax"),
                rs.getBigDecimal("round_off"), rs.getBigDecimal("grand_total"), rs.getObject("converted_invoice_id", UUID.class), rs.getString("converted_doc_no"), conv == null ? null : conv.toInstant(),
                rs.getString("cancel_reason"), rs.getObject("idempotency_key", UUID.class), rs.getLong("version"), rs.getLong("line_count"));
    }

    public long count(UUID tenantId, Filter f) {
        Long n = jdbc.queryForObject("select count(*) from quotation q" + where(f), params(tenantId, f), Long.class);
        return n == null ? 0 : n;
    }

    public List<Header> page(UUID tenantId, Filter f, int offset, int limit) {
        return jdbc.query(SELECT + where(f) + " order by q.doc_date desc, q.doc_no desc, q.id offset :offset limit :limit", params(tenantId, f).addValue("offset", offset).addValue("limit", limit), (rs, n) -> header(rs));
    }

    public Optional<Header> find(UUID tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(SELECT + " where q.tenant_id = :t and q.id = :id" + (forUpdate ? " for update of q" : ""), new MapSqlParameterSource("t", tenantId).addValue("id", id), (rs, n) -> header(rs)).stream().findFirst();
    }

    public Optional<Header> findByKey(UUID tenantId, UUID key) {
        return jdbc.query(SELECT + " where q.tenant_id = :t and q.idempotency_key = :k", new MapSqlParameterSource("t", tenantId).addValue("k", key), (rs, n) -> header(rs)).stream().findFirst();
    }

    public List<Line> lines(UUID tenantId, UUID id) {
        return jdbc.query("select * from quotation_line where tenant_id = :t and quotation_id = :id order by line_no", new MapSqlParameterSource("t", tenantId).addValue("id", id),
                (rs, n) -> new Line(rs.getInt("line_no"), rs.getObject("item_id", UUID.class), rs.getString("item_name"), rs.getString("pack_label"), rs.getString("hsn_code"), rs.getBigDecimal("qty"),
                        rs.getBigDecimal("loose_qty"), rs.getBigDecimal("mrp"), rs.getBigDecimal("rate"), rs.getBigDecimal("discount_pct"), rs.getBigDecimal("gst_rate"), rs.getBigDecimal("taxable"),
                        rs.getBigDecimal("tax"), rs.getBigDecimal("total")));
    }

    public void insert(NewHeader h, List<Line> lines) {
        jdbc.update("insert into quotation (id, tenant_id, branch_id, fy_id, doc_no, doc_date, valid_until, party_id, customer_name, notes, bill_discount_pct, subtotal, discount, taxable, tax, round_off, grand_total, "
                + "idempotency_key, created_at, created_by, updated_at, updated_by) values (:id, :t, :b, :fy, :no, :d, :v, :p, :cn, :notes, :bd, :sub, :disc, :tx, :tax, :ro, :gt, :k, :now, :u, :now, :u)",
                new MapSqlParameterSource("id", h.id()).addValue("t", h.tenantId()).addValue("b", h.branchId()).addValue("fy", h.fyId()).addValue("no", h.docNo()).addValue("d", Date.valueOf(h.docDate()))
                        .addValue("v", Date.valueOf(h.validUntil())).addValue("p", h.partyId(), Types.OTHER).addValue("cn", h.customerName()).addValue("notes", h.notes()).addValue("bd", h.billDiscountPct())
                        .addValue("sub", h.subtotal()).addValue("disc", h.discount()).addValue("tx", h.taxable()).addValue("tax", h.tax()).addValue("ro", h.roundOff()).addValue("gt", h.grandTotal())
                        .addValue("k", h.idempotencyKey(), Types.OTHER).addValue("now", Timestamp.from(h.now())).addValue("u", h.userId(), Types.OTHER));
        for (Line l : lines) {
            jdbc.update("insert into quotation_line (id, tenant_id, quotation_id, line_no, item_id, item_name, pack_label, hsn_code, qty, loose_qty, mrp, rate, discount_pct, gst_rate, taxable, tax, total) "
                    + "values (:id, :t, :q, :no, :item, :name, :pack, :hsn, :qty, :loose, :mrp, :rate, :dp, :gst, :tx, :tax, :tot)",
                    new MapSqlParameterSource("id", UUID.randomUUID()).addValue("t", h.tenantId()).addValue("q", h.id()).addValue("no", l.lineNo()).addValue("item", l.itemId()).addValue("name", l.itemName())
                            .addValue("pack", l.packLabel()).addValue("hsn", l.hsnCode()).addValue("qty", l.qty()).addValue("loose", l.looseQty()).addValue("mrp", l.mrp()).addValue("rate", l.rate())
                            .addValue("dp", l.discountPct()).addValue("gst", l.gstRate()).addValue("tx", l.taxable()).addValue("tax", l.tax()).addValue("tot", l.total()));
        }
    }

    public void markConverted(UUID tenantId, UUID id, UUID invoiceId, String docNo, UUID userId, Instant now) {
        jdbc.update("update quotation set status = 'CONVERTED', converted_invoice_id = :inv, converted_doc_no = :no, converted_at = :now, converted_by = :u, updated_at = :now, updated_by = :u, version = version + 1 where tenant_id = :t and id = :id",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("inv", invoiceId).addValue("no", docNo).addValue("now", Timestamp.from(now)).addValue("u", userId, Types.OTHER));
    }

    public void markCancelled(UUID tenantId, UUID id, String reason, UUID userId, Instant now) {
        jdbc.update("update quotation set status = 'CANCELLED', cancelled_at = :now, cancelled_by = :u, cancel_reason = :why, updated_at = :now, updated_by = :u, version = version + 1 where tenant_id = :t and id = :id",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("why", reason).addValue("now", Timestamp.from(now)).addValue("u", userId, Types.OTHER));
    }
}
