package com.setupsworks.meno.modules.returns.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Purchase returns (RET-03), read side: plain JDBC under the caller's RLS tenant, filtering on tenant_id as well.
 * Reads join the branch, supplier, reason label and purchase invoice number the screens show. Never string-concatenates
 * a value: only fixed SQL fragments are joined. Nothing is written here: posting a return is the Purchase return page.
 */
@Repository
public class PurchaseReturnStore {

    public record Header(UUID id, UUID branchId, String branchName, UUID fyId, String docNo, LocalDate docDate,
            UUID supplierId, String supplierCode, String supplierName, UUID invoiceId, String invoiceDocNo,
            String supplierInvoiceNo, String reason, String reasonLabel, String notes, String status,
            BigDecimal taxableTotal, BigDecimal cgstTotal, BigDecimal sgstTotal, BigDecimal igstTotal,
            BigDecimal cessTotal, BigDecimal roundOff, BigDecimal grandTotal, Instant postedAt, Instant cancelledAt,
            String cancelReason, Instant createdAt, long version, int lineCount, String debitNoteNo) {
    }

    public record Line(int lineNo, UUID itemId, String itemCode, String itemName, UUID batchId, String batchNo,
            LocalDate expiryDate, BigDecimal qty, BigDecimal rate, BigDecimal taxable, BigDecimal gstRate,
            BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal lineTotal) {
    }

    public record Reason(String code, String label) {
    }

    /** List filters; every one is optional. {@code pattern} is the already-escaped LIKE pattern. */
    public record Filter(String status, UUID supplierId, UUID branchId, String reason, String pattern, LocalDate from,
            LocalDate to) {
    }

    private static final String SELECT = """
            select r.id, r.branch_id, b.name as branch_name, r.fy_id, r.doc_no, r.doc_date, r.party_id,
                   p.code as supplier_code, p.name as supplier_name, r.invoice_id, pi.doc_no as invoice_doc_no,
                   pi.supplier_invoice_no, r.reason, lo.label as reason_label, r.notes, r.status, r.taxable_total,
                   r.cgst_total, r.sgst_total, r.igst_total, r.cess_total, r.round_off, r.grand_total, r.posted_at,
                   r.cancelled_at, r.cancel_reason, r.created_at, r.version,
                   (select count(*) from purchase_return_line l
                     where l.tenant_id = r.tenant_id and l.return_id = r.id) as line_count,
                   (select n.doc_no from purchase_debit_note n
                     where n.tenant_id = r.tenant_id and n.return_id = r.id and n.status = 'POSTED') as debit_note_no
              from purchase_return r
              join branch b on b.id = r.branch_id and b.tenant_id = r.tenant_id
              join party p on p.id = r.party_id and p.tenant_id = r.tenant_id
              join lookup_option lo on lo.list_code = r.reason_list and lo.code = r.reason
              left join purchase_invoice pi on pi.id = r.invoice_id and pi.tenant_id = r.tenant_id
             where r.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    PurchaseReturnStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Header> find(UUID tenantId, UUID id) {
        return jdbc.query(SELECT + " and r.id = :id", tenant(tenantId).addValue("id", id), PurchaseReturnStore::header)
                .stream().findFirst();
    }

    public List<Line> lines(UUID tenantId, UUID returnId) {
        return jdbc.query("""
                select l.line_no, l.item_id, i.code as item_code, i.name as item_name, l.batch_id, bt.batch_no,
                       bt.expiry_date, l.qty, l.rate, l.taxable, l.gst_rate, l.cgst, l.sgst, l.igst, l.line_total
                  from purchase_return_line l
                  join item i on i.id = l.item_id and i.tenant_id = l.tenant_id
                  join batch bt on bt.id = l.batch_id and bt.tenant_id = l.tenant_id
                 where l.tenant_id = :tenantId and l.return_id = :returnId order by l.line_no""",
                tenant(tenantId).addValue("returnId", returnId),
                (rs, n) -> new Line(rs.getInt("line_no"), rs.getObject("item_id", UUID.class),
                        rs.getString("item_code"), rs.getString("item_name"), rs.getObject("batch_id", UUID.class),
                        rs.getString("batch_no"), rs.getDate("expiry_date").toLocalDate(), rs.getBigDecimal("qty"),
                        rs.getBigDecimal("rate"), rs.getBigDecimal("taxable"), rs.getBigDecimal("gst_rate"),
                        rs.getBigDecimal("cgst"), rs.getBigDecimal("sgst"), rs.getBigDecimal("igst"),
                        rs.getBigDecimal("line_total")));
    }

    /** The reasons a return can have, in display order (platform list purchase_return_reason). */
    public List<Reason> reasons() {
        return jdbc.query("""
                select code, label from lookup_option
                 where list_code = 'purchase_return_reason' and active order by sort_order""",
                new MapSqlParameterSource(), (rs, n) -> new Reason(rs.getString("code"), rs.getString("label")));
    }

    public long count(UUID tenantId, Filter f) {
        MapSqlParameterSource p = tenant(tenantId);
        Long n = jdbc.queryForObject("select count(*) from (" + SELECT + filter(f, p) + ") x", p, Long.class);
        return n == null ? 0 : n;
    }

    /** Newest first; ties by creation then id (UUIDv7, time-ordered) so pages never overlap. */
    public List<Header> page(UUID tenantId, Filter f, int offset, int limit) {
        MapSqlParameterSource p = tenant(tenantId).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(SELECT + filter(f, p)
                + " order by r.doc_date desc, r.created_at desc, r.id desc offset :offset limit :limit", p,
                PurchaseReturnStore::header);
    }

    private static MapSqlParameterSource tenant(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    private static String filter(Filter f, MapSqlParameterSource p) {
        List<String> c = new ArrayList<>();
        if (f.status() != null) {
            c.add("r.status = :status");
            p.addValue("status", f.status());
        }
        if (f.supplierId() != null) {
            c.add("r.party_id = :supplierId");
            p.addValue("supplierId", f.supplierId());
        }
        if (f.branchId() != null) {
            c.add("r.branch_id = :branchId");
            p.addValue("branchId", f.branchId());
        }
        if (f.reason() != null) {
            c.add("r.reason = :reason");
            p.addValue("reason", f.reason());
        }
        if (f.pattern() != null) {
            c.add("(lower(r.doc_no) like :pattern escape '\\' or lower(p.name) like :pattern escape '\\')");
            p.addValue("pattern", f.pattern());
        }
        if (f.from() != null) {
            c.add("r.doc_date >= :from");
            p.addValue("from", f.from());
        }
        if (f.to() != null) {
            c.add("r.doc_date <= :to");
            p.addValue("to", f.to());
        }
        return c.isEmpty() ? "" : " and " + String.join(" and ", c);
    }

    /** The LIKE pattern for a typed search: case-insensitive "contains", with the wildcards escaped. */
    public static String likePattern(String search) {
        return "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    private static Header header(ResultSet rs, int n) throws SQLException {
        return new Header(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                rs.getString("branch_name"), rs.getObject("fy_id", UUID.class), rs.getString("doc_no"),
                rs.getDate("doc_date").toLocalDate(), rs.getObject("party_id", UUID.class),
                rs.getString("supplier_code"), rs.getString("supplier_name"), rs.getObject("invoice_id", UUID.class),
                rs.getString("invoice_doc_no"), rs.getString("supplier_invoice_no"), rs.getString("reason"),
                rs.getString("reason_label"), rs.getString("notes"), rs.getString("status"),
                rs.getBigDecimal("taxable_total"), rs.getBigDecimal("cgst_total"), rs.getBigDecimal("sgst_total"),
                rs.getBigDecimal("igst_total"), rs.getBigDecimal("cess_total"), rs.getBigDecimal("round_off"),
                rs.getBigDecimal("grand_total"), instant(rs, "posted_at"), instant(rs, "cancelled_at"),
                rs.getString("cancel_reason"), instant(rs, "created_at"), rs.getLong("version"),
                rs.getInt("line_count"), rs.getString("debit_note_no"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
