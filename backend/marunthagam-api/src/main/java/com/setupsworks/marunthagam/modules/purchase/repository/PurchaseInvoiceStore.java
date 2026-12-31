package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Purchase invoices, read side (PUR-02 list): plain JDBC under the caller's RLS tenant, filtering on tenant_id as
 * well. Joins the branch and supplier names the screen shows. Only fixed SQL fragments are joined; every value is a
 * bound parameter.
 */
@Repository
public class PurchaseInvoiceStore {

    public record Row(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate, UUID supplierId,
            String supplierName, String supplierInvoiceNo, LocalDate supplierInvoiceDate, String status,
            BigDecimal taxableTotal, BigDecimal taxTotal, BigDecimal discountTotal, BigDecimal grandTotal,
            long version) {
    }

    /** List filters; every one is optional. {@code pattern} is the already-escaped LIKE pattern. */
    public record Filter(String status, UUID supplierId, UUID branchId, String pattern, LocalDate from, LocalDate to) {
    }

    private static final String SELECT = """
            select i.id, i.branch_id, b.name as branch_name, i.doc_no, i.doc_date, i.party_id, p.name as supplier_name,
                   i.supplier_invoice_no, i.supplier_invoice_date, i.status, i.taxable_total,
                   i.cgst_total + i.sgst_total + i.igst_total + i.cess_total as tax_total, i.discount_total,
                   i.grand_total, i.version
              from purchase_invoice i
              join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
              join party p on p.id = i.party_id and p.tenant_id = i.tenant_id
             where i.tenant_id = :tenantId""";

    private final NamedParameterJdbcTemplate jdbc;

    PurchaseInvoiceStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long count(UUID tenantId, Filter f) {
        MapSqlParameterSource p = tenant(tenantId);
        Long n = jdbc.queryForObject("select count(*) from (" + SELECT + filter(f, p) + ") x", p, Long.class);
        return n == null ? 0 : n;
    }

    /** Newest first by invoice date, ties by id (UUIDv7, time-ordered) so pages never overlap. */
    public List<Row> page(UUID tenantId, Filter f, int offset, int limit) {
        MapSqlParameterSource p = tenant(tenantId).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(SELECT + filter(f, p) + " order by i.doc_date desc, i.id desc offset :offset limit :limit",
                p, PurchaseInvoiceStore::row);
    }

    private static MapSqlParameterSource tenant(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId);
    }

    private static String filter(Filter f, MapSqlParameterSource p) {
        List<String> c = new ArrayList<>();
        if (f.status() != null) {
            c.add("i.status = :status");
            p.addValue("status", f.status());
        }
        if (f.supplierId() != null) {
            c.add("i.party_id = :supplierId");
            p.addValue("supplierId", f.supplierId());
        }
        if (f.branchId() != null) {
            c.add("i.branch_id = :branchId");
            p.addValue("branchId", f.branchId());
        }
        if (f.pattern() != null) {
            c.add("(lower(i.doc_no) like :pattern escape '\\' or lower(i.supplier_invoice_no) like :pattern "
                    + "escape '\\' or lower(p.name) like :pattern escape '\\')");
            p.addValue("pattern", f.pattern());
        }
        if (f.from() != null) {
            c.add("i.doc_date >= :from");
            p.addValue("from", f.from());
        }
        if (f.to() != null) {
            c.add("i.doc_date <= :to");
            p.addValue("to", f.to());
        }
        return c.isEmpty() ? "" : " and " + String.join(" and ", c);
    }

    private static Row row(ResultSet rs, int n) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                rs.getString("branch_name"), rs.getString("doc_no"), rs.getDate("doc_date").toLocalDate(),
                rs.getObject("party_id", UUID.class), rs.getString("supplier_name"),
                rs.getString("supplier_invoice_no"), rs.getDate("supplier_invoice_date").toLocalDate(),
                rs.getString("status"), rs.getBigDecimal("taxable_total"), rs.getBigDecimal("tax_total"),
                rs.getBigDecimal("discount_total"), rs.getBigDecimal("grand_total"), rs.getLong("version"));
    }
}
