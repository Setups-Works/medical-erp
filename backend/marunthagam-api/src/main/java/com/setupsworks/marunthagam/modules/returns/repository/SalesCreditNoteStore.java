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
 * Credit notes given to customers (RET-02), read side: plain JDBC under the caller's RLS tenant, filtering on
 * tenant_id as well. The sales module has no facade yet, so the invoice number is read with a join on
 * {@code sales_invoice} (like {@link SalesReturnStore}); replace the join when a sales api exists. Only fixed SQL
 * fragments are joined; every value is a bound parameter. Nothing is written here.
 */
@Repository
public class SalesCreditNoteStore {

    public record Header(UUID id, UUID branchId, String branchName, UUID fyId, String creditNoteNo, LocalDate noteDate,
            UUID partyId, String customerName, String customerGstin, UUID salesReturnId, String salesReturnNo,
            LocalDate salesReturnDate, UUID salesInvoiceId, String salesInvoiceNo, LocalDate salesInvoiceDate,
            String settleMode, String settleLabel, String notes, String status, BigDecimal taxableTotal,
            BigDecimal cgstTotal, BigDecimal sgstTotal, BigDecimal igstTotal, BigDecimal cessTotal,
            BigDecimal roundOff, BigDecimal grandTotal, Instant postedAt, Instant cancelledAt, String cancelReason,
            Instant createdAt, long version) {
    }

    public record SettleOption(String code, String label) {
    }

    /** Totals over the whole filtered set. {@code netTotal} counts POSTED notes only. */
    public record Summary(long noteCount, BigDecimal netTotal, long draftCount) {
    }

    /** List filters; every one is optional. {@code pattern} is the already-escaped LIKE pattern. */
    public record Filter(String status, UUID partyId, UUID branchId, String settleMode, String pattern, LocalDate from,
            LocalDate to) {
    }

    private static final String FROM = """
              from sales_credit_note n
              join branch b on b.id = n.branch_id and b.tenant_id = n.tenant_id
              left join party p on p.id = n.party_id and p.tenant_id = n.tenant_id
              left join sales_return r on r.id = n.sales_return_id and r.tenant_id = n.tenant_id
              left join sales_invoice si on si.id = n.sales_invoice_id and si.tenant_id = n.tenant_id
              left join lookup_option lo on lo.list_code = n.settle_list and lo.code = n.settle_mode
             where n.tenant_id = :tenantId""";

    private static final String SELECT = """
            select n.id, n.branch_id, b.name as branch_name, n.fy_id, n.credit_note_no, n.note_date, n.party_id,
                   coalesce(n.customer_name, p.name) as customer_name, n.customer_gstin, n.sales_return_id,
                   r.return_no as sales_return_no, r.return_date as sales_return_date, n.sales_invoice_id,
                   si.doc_no as sales_invoice_no, si.doc_date as sales_invoice_date, n.settle_mode,
                   lo.label as settle_label, n.notes, n.status, n.taxable_total, n.cgst_total, n.sgst_total,
                   n.igst_total, n.cess_total, n.round_off, n.grand_total, n.posted_at, n.cancelled_at,
                   n.cancel_reason, n.created_at, n.version
            """;

    private final NamedParameterJdbcTemplate jdbc;

    SalesCreditNoteStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Header> find(UUID tenantId, UUID id) {
        return jdbc.query(SELECT + FROM + " and n.id = :id", tenant(tenantId).addValue("id", id),
                SalesCreditNoteStore::header).stream().findFirst();
    }

    /** The settlement choices, in display order (platform list credit_note_settle_mode). */
    public List<SettleOption> settleOptions() {
        return jdbc.query("""
                select code, label from lookup_option
                 where list_code = 'credit_note_settle_mode' and active order by sort_order""",
                new MapSqlParameterSource(),
                (rs, n) -> new SettleOption(rs.getString("code"), rs.getString("label")));
    }

    public Summary summary(UUID tenantId, Filter f) {
        MapSqlParameterSource p = tenant(tenantId);
        String where = filter(f, p);
        return jdbc.queryForObject("""
                select count(*) as note_count,
                       coalesce(sum(n.grand_total) filter (where n.status = 'POSTED'), 0) as net_total,
                       count(*) filter (where n.status = 'DRAFT') as draft_count
                """ + FROM + where, p, (rs, n) -> new Summary(rs.getLong("note_count"),
                rs.getBigDecimal("net_total"), rs.getLong("draft_count")));
    }

    /** Newest first; ties by creation then id (UUIDv7, time-ordered) so pages never overlap. */
    public List<Header> page(UUID tenantId, Filter f, int offset, int limit) {
        MapSqlParameterSource p = tenant(tenantId).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(SELECT + FROM + filter(f, p)
                + " order by n.note_date desc, n.created_at desc, n.id desc offset :offset limit :limit", p,
                SalesCreditNoteStore::header);
    }

    public boolean branchExists(UUID tenantId, UUID branchId) {
        return exists("select 1 from branch where tenant_id = :tenantId and id = :id", tenantId, branchId);
    }

    /** A customer or retailer of the tenant (a supplier or doctor is not someone a credit note goes to). */
    public boolean customerExists(UUID tenantId, UUID partyId) {
        return exists("select 1 from party where tenant_id = :tenantId and id = :id "
                + "and party_type in ('CUSTOMER', 'RETAILER')", tenantId, partyId);
    }

    private boolean exists(String sql, UUID tenantId, UUID id) {
        return !jdbc.queryForList(sql + " limit 1", tenant(tenantId).addValue("id", id), Integer.class).isEmpty();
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
        if (f.partyId() != null) {
            c.add("n.party_id = :partyId");
            p.addValue("partyId", f.partyId());
        }
        if (f.branchId() != null) {
            c.add("n.branch_id = :branchId");
            p.addValue("branchId", f.branchId());
        }
        if (f.settleMode() != null) {
            c.add("n.settle_mode = :settleMode");
            p.addValue("settleMode", f.settleMode());
        }
        if (f.pattern() != null) {
            c.add("(lower(n.credit_note_no) like :pattern escape '\\' or lower(coalesce(n.customer_name, p.name)) "
                    + "like :pattern escape '\\' or lower(r.return_no) like :pattern escape '\\')");
            p.addValue("pattern", f.pattern());
        }
        if (f.from() != null) {
            c.add("n.note_date >= :from");
            p.addValue("from", f.from());
        }
        if (f.to() != null) {
            c.add("n.note_date <= :to");
            p.addValue("to", f.to());
        }
        return c.isEmpty() ? "" : " and " + String.join(" and ", c);
    }

    private static Header header(ResultSet rs, int n) throws SQLException {
        return new Header(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                rs.getString("branch_name"), rs.getObject("fy_id", UUID.class), rs.getString("credit_note_no"),
                rs.getDate("note_date").toLocalDate(), rs.getObject("party_id", UUID.class),
                rs.getString("customer_name"), rs.getString("customer_gstin"),
                rs.getObject("sales_return_id", UUID.class), rs.getString("sales_return_no"),
                date(rs, "sales_return_date"), rs.getObject("sales_invoice_id", UUID.class),
                rs.getString("sales_invoice_no"), date(rs, "sales_invoice_date"), rs.getString("settle_mode"),
                rs.getString("settle_label"), rs.getString("notes"), rs.getString("status"),
                rs.getBigDecimal("taxable_total"), rs.getBigDecimal("cgst_total"), rs.getBigDecimal("sgst_total"),
                rs.getBigDecimal("igst_total"), rs.getBigDecimal("cess_total"), rs.getBigDecimal("round_off"),
                rs.getBigDecimal("grand_total"), instant(rs, "posted_at"), instant(rs, "cancelled_at"),
                rs.getString("cancel_reason"), instant(rs, "created_at"), rs.getLong("version"));
    }

    private static LocalDate date(ResultSet rs, String column) throws SQLException {
        java.sql.Date d = rs.getDate(column);
        return d == null ? null : d.toLocalDate();
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
