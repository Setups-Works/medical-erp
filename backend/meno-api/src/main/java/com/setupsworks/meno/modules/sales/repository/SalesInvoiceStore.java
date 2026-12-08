package com.setupsworks.meno.modules.sales.repository;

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
 * Sales invoices, read side (POS-20 list and details): plain JDBC under the caller's RLS tenant, filtering on tenant_id as well.
 * Joins the branch name and, for a named customer, the party. Drafts are never read. Only fixed SQL fragments are
 * joined; every value is a bound parameter.
 */
@Repository
public class SalesInvoiceStore {

    public record Row(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName, String customerName,
            String customerGstin, UUID partyId, String status, long lineCount, BigDecimal gross, BigDecimal discount,
            BigDecimal taxable, BigDecimal tax, BigDecimal roundOff, BigDecimal net, Instant postedAt) {
    }

    /** Totals over the whole filtered set. {@code netTotal} leaves cancelled invoices out. */
    public record Summary(long invoiceCount, BigDecimal netTotal, long cancelledCount) {
    }

    /** List filters; every one is optional. {@code status} is POSTED or CANCELLED (null = both). */
    public record Filter(String status, UUID partyId, UUID branchId, String pattern, LocalDate from, LocalDate to) {
    }

    /** One invoice with everything the details page shows besides its lines. */
    public record Header(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName, UUID companyId,
            String companyName, String status, String saleType, UUID partyId, String customerName,
            String customerGstin, String paymentModeLabel, BigDecimal gross, BigDecimal discount, BigDecimal taxable,
            BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal cess, BigDecimal roundOff, BigDecimal net,
            Instant postedAt, Instant cancelledAt, String cancelReason, String createdByName, long version) {
    }

    /** One invoice line as stored (a snapshot: the item name, batch and tax are what was sold, not today's master). */
    public record Line(UUID id, int lineNo, UUID itemId, String itemName, String batchNo, LocalDate expiryDate,
            BigDecimal qty, BigDecimal freeQty, BigDecimal mrp, BigDecimal rate, BigDecimal discountPct,
            BigDecimal discount, BigDecimal gstRate, BigDecimal taxable, BigDecimal cgst, BigDecimal sgst,
            BigDecimal igst, BigDecimal lineTotal) {
    }

    private static final String FROM = """
              from sales_invoice i
              join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
              left join party p on p.id = i.party_id and p.tenant_id = i.tenant_id
             where i.tenant_id = :tenantId and i.status <> 'DRAFT'""";

    private final NamedParameterJdbcTemplate jdbc;

    SalesInvoiceStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Summary summary(UUID tenantId, Filter f) {
        MapSqlParameterSource p = tenant(tenantId);
        String where = filter(f, p);
        return jdbc.queryForObject("""
                select count(*) as invoice_count,
                       coalesce(sum(i.grand_total) filter (where i.status <> 'CANCELLED'), 0) as net_total,
                       count(*) filter (where i.status = 'CANCELLED') as cancelled_count
                """ + FROM + where, p, (rs, n) -> new Summary(rs.getLong("invoice_count"),
                rs.getBigDecimal("net_total"), rs.getLong("cancelled_count")));
    }

    /** Newest first by invoice date, ties by id (UUIDv7, time-ordered) so pages never overlap. */
    public List<Row> page(UUID tenantId, Filter f, int offset, int limit) {
        MapSqlParameterSource p = tenant(tenantId).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query("""
                select i.id, i.doc_no, i.doc_date, i.branch_id, b.name as branch_name,
                       coalesce(i.customer_name, p.name) as customer_name, i.customer_gstin, i.party_id, i.status,
                       (select count(*) from sales_line l where l.tenant_id = i.tenant_id and l.invoice_id = i.id)
                           as line_count,
                       i.gross_total, i.discount_total, i.taxable_total,
                       i.cgst_total + i.sgst_total + i.igst_total + i.cess_total as tax_total, i.round_off,
                       i.grand_total, i.posted_at
                """ + FROM + filter(f, p) + " order by i.doc_date desc, i.id desc offset :offset limit :limit", p,
                SalesInvoiceStore::row);
    }

    /** One non-draft invoice of the tenant; empty for an unknown id, another tenant's id or a draft. */
    public Optional<Header> find(UUID tenantId, UUID id) {
        MapSqlParameterSource p = tenant(tenantId).addValue("id", id);
        return jdbc.query("""
                select i.id, i.doc_no, i.doc_date, i.branch_id, b.name as branch_name, i.company_id,
                       (select c.legal_name from company c where c.id = i.company_id and c.tenant_id = i.tenant_id)
                           as company_name,
                       i.status, i.sale_type, i.party_id, coalesce(i.customer_name, p.name) as customer_name,
                       i.customer_gstin, i.payment_mode_label, i.gross_total, i.discount_total, i.taxable_total,
                       i.cgst_total, i.sgst_total, i.igst_total, i.cess_total, i.round_off, i.grand_total,
                       i.posted_at, i.cancelled_at, i.cancel_reason,
                       (select u.full_name from app_user u where u.id = i.created_by and u.tenant_id = i.tenant_id)
                           as created_by_name, i.version
                """ + FROM + " and i.id = :id", p, SalesInvoiceStore::header).stream().findFirst();
    }

    /** The lines of an invoice in the order they were entered. */
    public List<Line> lines(UUID tenantId, UUID invoiceId) {
        return jdbc.query("""
                select id, line_no, item_id, item_name, batch_no, expiry_date, qty, free_qty, mrp, rate, discount_pct,
                       discount, gst_rate, taxable, cgst, sgst, igst, line_total
                  from sales_line
                 where tenant_id = :tenantId and invoice_id = :id
                 order by line_no""", tenant(tenantId).addValue("id", invoiceId), SalesInvoiceStore::line);
    }

    public boolean branchExists(UUID tenantId, UUID branchId) {
        return exists("select 1 from branch where tenant_id = :tenantId and id = :id", tenantId, branchId);
    }

    /** A customer or retailer of the tenant (a supplier or doctor is not someone an invoice is made out to). */
    public boolean customerExists(UUID tenantId, UUID partyId) {
        return exists("select 1 from party where tenant_id = :tenantId and id = :id "
                + "and party_type in ('CUSTOMER', 'RETAILER')", tenantId, partyId);
    }

    private boolean exists(String sql, UUID tenantId, UUID id) {
        return !jdbc.queryForList(sql + " limit 1", tenant(tenantId).addValue("id", id), Integer.class).isEmpty();
    }

    /** The LIKE pattern for a typed search: case-insensitive "contains", with the wildcards escaped. */
    public static String likePattern(String search) {
        return "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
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
        if (f.partyId() != null) {
            c.add("i.party_id = :partyId");
            p.addValue("partyId", f.partyId());
        }
        if (f.branchId() != null) {
            c.add("i.branch_id = :branchId");
            p.addValue("branchId", f.branchId());
        }
        if (f.pattern() != null) {
            c.add("(lower(i.doc_no) like :pattern escape '\\' or lower(coalesce(i.customer_name, p.name)) "
                    + "like :pattern escape '\\' or lower(i.customer_gstin) like :pattern escape '\\')");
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

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }

    private static Header header(ResultSet rs, int n) throws SQLException {
        return new Header(rs.getObject("id", UUID.class), rs.getString("doc_no"), rs.getDate("doc_date").toLocalDate(),
                rs.getObject("branch_id", UUID.class), rs.getString("branch_name"),
                rs.getObject("company_id", UUID.class), rs.getString("company_name"), rs.getString("status"),
                rs.getString("sale_type"), rs.getObject("party_id", UUID.class), rs.getString("customer_name"),
                rs.getString("customer_gstin"), rs.getString("payment_mode_label"), rs.getBigDecimal("gross_total"),
                rs.getBigDecimal("discount_total"), rs.getBigDecimal("taxable_total"), rs.getBigDecimal("cgst_total"),
                rs.getBigDecimal("sgst_total"), rs.getBigDecimal("igst_total"), rs.getBigDecimal("cess_total"),
                rs.getBigDecimal("round_off"), rs.getBigDecimal("grand_total"), instant(rs, "posted_at"),
                instant(rs, "cancelled_at"), rs.getString("cancel_reason"), rs.getString("created_by_name"),
                rs.getLong("version"));
    }

    private static Line line(ResultSet rs, int n) throws SQLException {
        java.sql.Date expiry = rs.getDate("expiry_date");
        return new Line(rs.getObject("id", UUID.class), rs.getInt("line_no"), rs.getObject("item_id", UUID.class),
                rs.getString("item_name"), rs.getString("batch_no"), expiry == null ? null : expiry.toLocalDate(),
                rs.getBigDecimal("qty"), rs.getBigDecimal("free_qty"), rs.getBigDecimal("mrp"),
                rs.getBigDecimal("rate"), rs.getBigDecimal("discount_pct"), rs.getBigDecimal("discount"),
                rs.getBigDecimal("gst_rate"), rs.getBigDecimal("taxable"), rs.getBigDecimal("cgst"),
                rs.getBigDecimal("sgst"), rs.getBigDecimal("igst"), rs.getBigDecimal("line_total"));
    }

    private static Row row(ResultSet rs, int n) throws SQLException {
        Timestamp posted = rs.getTimestamp("posted_at");
        return new Row(rs.getObject("id", UUID.class), rs.getString("doc_no"), rs.getDate("doc_date").toLocalDate(),
                rs.getObject("branch_id", UUID.class), rs.getString("branch_name"), rs.getString("customer_name"),
                rs.getString("customer_gstin"), rs.getObject("party_id", UUID.class), rs.getString("status"),
                rs.getLong("line_count"), rs.getBigDecimal("gross_total"), rs.getBigDecimal("discount_total"),
                rs.getBigDecimal("taxable_total"), rs.getBigDecimal("tax_total"), rs.getBigDecimal("round_off"),
                rs.getBigDecimal("grand_total"), posted == null ? null : posted.toInstant());
    }
}
