package com.setupsworks.marunthagam.modules.returns.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Supplier debit notes (RET-03), read side: plain JDBC under the caller's RLS tenant, filtering on tenant_id as well.
 * Only fixed SQL fragments are joined, never a value. Nothing is written here.
 */
@Repository
public class DebitNoteStore {

    public record Row(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate, UUID supplierId,
            String supplierCode, String supplierName, UUID returnId, String returnDocNo, String returnReasonLabel,
            String notes, String status, BigDecimal taxableTotal, BigDecimal cgstTotal, BigDecimal sgstTotal,
            BigDecimal igstTotal, BigDecimal cessTotal, BigDecimal roundOff, BigDecimal grandTotal, Instant postedAt,
            Instant cancelledAt, String cancelReason, Instant createdAt, long version) {
    }

    /** List filters; every one is optional. {@code pattern} is the already-escaped LIKE pattern. */
    public record Filter(String status, UUID supplierId, String pattern, LocalDate from, LocalDate to) {
    }

    private static final String SELECT = """
            select n.id, n.branch_id, b.name as branch_name, n.doc_no, n.doc_date, n.party_id,
                   p.code as supplier_code, p.name as supplier_name, n.return_id, r.doc_no as return_doc_no,
                   lo.label as return_reason_label, n.notes, n.status, n.taxable_total, n.cgst_total, n.sgst_total,
                   n.igst_total, n.cess_total, n.round_off, n.grand_total, n.posted_at, n.cancelled_at,
                   n.cancel_reason, n.created_at, n.version
              from purchase_debit_note n
              join branch b on b.id = n.branch_id and b.tenant_id = n.tenant_id
              join party p on p.id = n.party_id and p.tenant_id = n.tenant_id
              left join purchase_return r on r.id = n.return_id and r.tenant_id = n.tenant_id
              left join lookup_option lo on lo.list_code = r.reason_list and lo.code = r.reason
             where n.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    DebitNoteStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Row> find(UUID tenantId, UUID id) {
        return jdbc.query(SELECT + " and n.id = :id", tenant(tenantId).addValue("id", id), DebitNoteStore::row)
                .stream().findFirst();
    }

    public long count(UUID tenantId, Filter f) {
        MapSqlParameterSource p = tenant(tenantId);
        Long n = jdbc.queryForObject("select count(*) from (" + SELECT + filter(f, p) + ") x", p, Long.class);
        return n == null ? 0 : n;
    }

    /** Newest first; ties by creation then id so pages never overlap. */
    public List<Row> page(UUID tenantId, Filter f, int offset, int limit) {
        MapSqlParameterSource p = tenant(tenantId).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(SELECT + filter(f, p)
                + " order by n.doc_date desc, n.created_at desc, n.id desc offset :offset limit :limit", p,
                DebitNoteStore::row);
    }

    private static MapSqlParameterSource tenant(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    private static String filter(Filter f, MapSqlParameterSource p) {
        List<String> c = new ArrayList<>();
        if (f.status() != null) {
            c.add("n.status = :status");
            p.addValue("status", f.status());
        }
        if (f.supplierId() != null) {
            c.add("n.party_id = :supplierId");
            p.addValue("supplierId", f.supplierId());
        }
        if (f.pattern() != null) {
            c.add("(lower(n.doc_no) like :pattern escape '\\' or lower(p.name) like :pattern escape '\\')");
            p.addValue("pattern", f.pattern());
        }
        if (f.from() != null) {
            c.add("n.doc_date >= :from");
            p.addValue("from", f.from());
        }
        if (f.to() != null) {
            c.add("n.doc_date <= :to");
            p.addValue("to", f.to());
        }
        return c.isEmpty() ? "" : " and " + String.join(" and ", c);
    }

    private static Row row(ResultSet rs, int n) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                rs.getString("branch_name"), rs.getString("doc_no"), rs.getDate("doc_date").toLocalDate(),
                rs.getObject("party_id", UUID.class), rs.getString("supplier_code"), rs.getString("supplier_name"),
                rs.getObject("return_id", UUID.class), rs.getString("return_doc_no"),
                rs.getString("return_reason_label"), rs.getString("notes"), rs.getString("status"),
                rs.getBigDecimal("taxable_total"), rs.getBigDecimal("cgst_total"), rs.getBigDecimal("sgst_total"),
                rs.getBigDecimal("igst_total"), rs.getBigDecimal("cess_total"), rs.getBigDecimal("round_off"),
                rs.getBigDecimal("grand_total"), instant(rs, "posted_at"), instant(rs, "cancelled_at"),
                rs.getString("cancel_reason"), instant(rs, "created_at"), rs.getLong("version"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
