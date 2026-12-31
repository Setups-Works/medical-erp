package com.setupsworks.marunthagam.modules.returns.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Sales returns (RET-01), read side: plain JDBC under the caller's RLS tenant, filtering on tenant_id as well. The
 * sales module has no facade yet, so the invoice number is read with a join on {@code sales_invoice}, the same way the
 * purchase returns read {@code purchase_invoice}; replace the join when a sales api exists. Only fixed SQL fragments
 * are joined; every value is a bound parameter. Nothing is written here.
 */
@Repository
public class SalesReturnStore {

    public record Header(UUID id, UUID branchId, String branchName, UUID fyId, String returnNo, LocalDate returnDate,
            UUID partyId, String customerName, UUID salesInvoiceId, String salesInvoiceNo, LocalDate salesInvoiceDate,
            String reasonCode, String reasonLabel, String notes, String status, BigDecimal taxableTotal,
            BigDecimal cgstTotal, BigDecimal sgstTotal, BigDecimal igstTotal, BigDecimal cessTotal,
            BigDecimal roundOff, BigDecimal grandTotal, Instant postedAt, Instant cancelledAt, String cancelReason,
            Instant createdAt, long version, int lineCount, boolean noBill) {
    }

    public record Line(int lineNo, UUID salesLineId, UUID itemId, String itemName, UUID batchId, String batchNo,
            BigDecimal qty, BigDecimal rate, BigDecimal gstRate, BigDecimal taxable, BigDecimal cgst,
            BigDecimal sgst, BigDecimal igst, BigDecimal lineTotal, String restockState, String inspectionResult) {
    }

    public record Reason(String code, String label) {
    }

    /** Totals over the whole filtered set. {@code netTotal} counts POSTED returns only. */
    public record Summary(long returnCount, BigDecimal netTotal, long draftCount) {
    }

    /** List filters; every one is optional. {@code pattern} is the already-escaped LIKE pattern. */
    public record Filter(String status, UUID partyId, UUID branchId, String reason, String pattern, LocalDate from,
            LocalDate to) {
    }

    /** A posted invoice a return can be made against. */
    public record InvoiceRef(UUID id, String docNo, LocalDate docDate, UUID partyId, String customerName,
            UUID branchId, String branchName, BigDecimal grandTotal) {
    }

    /** A sold line with how much has already come back (DRAFT and POSTED returns, not CANCELLED). */
    public record InvoiceLine(UUID id, int lineNo, UUID itemId, String itemName, UUID batchId, String batchNo,
            LocalDate expiryDate, BigDecimal qty, BigDecimal rate, BigDecimal gstRate, BigDecimal taxable,
            BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal lineTotal, BigDecimal returnedQty) {

        /** As if {@code own} of it had not been returned yet. */
        public InvoiceLine without(BigDecimal own) {
            return new InvoiceLine(id, lineNo, itemId, itemName, batchId, batchNo, expiryDate, qty, rate, gstRate, taxable, cgst,
                    sgst, igst, lineTotal, returnedQty.subtract(own));
        }
    }

    private static final String INVOICE_SELECT = """
            select i.id, i.doc_no, i.doc_date, i.party_id, coalesce(i.customer_name, p.name) as customer_name,
                   i.branch_id, b.name as branch_name, i.grand_total
              from sales_invoice i
              join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
              left join party p on p.id = i.party_id and p.tenant_id = i.tenant_id
             where i.tenant_id = :tenantId and i.status = 'POSTED' and i.branch_id in (:branchIds)""";

    private static final String FROM = """
              from sales_return r
              join branch b on b.id = r.branch_id and b.tenant_id = r.tenant_id
              join lookup_option lo on lo.list_code = r.reason_list and lo.code = r.reason_code
              left join party p on p.id = r.party_id and p.tenant_id = r.tenant_id
              left join sales_invoice si on si.id = r.sales_invoice_id and si.tenant_id = r.tenant_id
             where r.tenant_id = :tenantId""";

    private static final String SELECT = """
            select r.id, r.branch_id, b.name as branch_name, r.fy_id, r.return_no, r.return_date, r.party_id,
                   coalesce(r.customer_name, p.name) as customer_name, r.sales_invoice_id,
                   si.doc_no as sales_invoice_no, si.doc_date as sales_invoice_date, r.reason_code,
                   lo.label as reason_label, r.notes, r.status, r.taxable_total, r.cgst_total, r.sgst_total,
                   r.igst_total, r.cess_total, r.round_off, r.grand_total, r.posted_at, r.cancelled_at,
                   r.cancel_reason, r.created_at, r.version, r.no_bill,
                   (select count(*) from sales_return_line l
                     where l.tenant_id = r.tenant_id and l.return_id = r.id) as line_count
            """;

    private final NamedParameterJdbcTemplate jdbc;

    SalesReturnStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Header> find(UUID tenantId, UUID id) {
        return jdbc.query(SELECT + FROM + " and r.id = :id", tenant(tenantId).addValue("id", id),
                SalesReturnStore::header).stream().findFirst();
    }

    public List<Line> lines(UUID tenantId, UUID returnId) {
        return jdbc.query("""
                select l.line_no, l.sales_line_id, l.item_id, l.item_name, l.batch_id, l.batch_no, l.qty, l.rate,
                       l.gst_rate, l.taxable, l.cgst, l.sgst, l.igst, l.line_total, l.restock_state,
                       l.inspection_result
                  from sales_return_line l
                 where l.tenant_id = :tenantId and l.return_id = :returnId order by l.line_no""",
                tenant(tenantId).addValue("returnId", returnId),
                (rs, n) -> new Line(rs.getInt("line_no"), rs.getObject("sales_line_id", UUID.class),
                        rs.getObject("item_id", UUID.class), rs.getString("item_name"),
                        rs.getObject("batch_id", UUID.class), rs.getString("batch_no"), rs.getBigDecimal("qty"),
                        rs.getBigDecimal("rate"), rs.getBigDecimal("gst_rate"), rs.getBigDecimal("taxable"),
                        rs.getBigDecimal("cgst"), rs.getBigDecimal("sgst"), rs.getBigDecimal("igst"),
                        rs.getBigDecimal("line_total"), rs.getString("restock_state"),
                        rs.getString("inspection_result")));
    }

    /** The reasons a return can have, in display order (platform list sales_return_reason). */
    public List<Reason> reasons() {
        return jdbc.query("""
                select code, label from lookup_option
                 where list_code = 'sales_return_reason' and active order by sort_order""",
                new MapSqlParameterSource(), (rs, n) -> new Reason(rs.getString("code"), rs.getString("label")));
    }

    public Summary summary(UUID tenantId, Filter f) {
        MapSqlParameterSource p = tenant(tenantId);
        String where = filter(f, p);
        return jdbc.queryForObject("""
                select count(*) as return_count,
                       coalesce(sum(r.grand_total) filter (where r.status = 'POSTED'), 0) as net_total,
                       count(*) filter (where r.status = 'DRAFT') as draft_count
                """ + FROM + where, p, (rs, n) -> new Summary(rs.getLong("return_count"),
                rs.getBigDecimal("net_total"), rs.getLong("draft_count")));
    }

    /** Newest first; ties by creation then id (UUIDv7, time-ordered) so pages never overlap. */
    public List<Header> page(UUID tenantId, Filter f, int offset, int limit) {
        MapSqlParameterSource p = tenant(tenantId).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query(SELECT + FROM + filter(f, p)
                + " order by r.return_date desc, r.created_at desc, r.id desc offset :offset limit :limit", p,
                SalesReturnStore::header);
    }

    /**
     * Posted invoices of the given branches, newest first. {@code pattern} (already-escaped LIKE text, may be null)
     * matches the invoice number or the customer name. The caller passes at least one branch.
     */
    public List<InvoiceRef> searchInvoices(UUID tenantId, Collection<UUID> branchIds, String pattern, int limit) {
        MapSqlParameterSource p = tenant(tenantId).addValue("branchIds", branchIds).addValue("limit", limit);
        String match = "";
        if (pattern != null) {
            match = " and (lower(i.doc_no) like :pattern escape '\\' "
                    + "or lower(coalesce(i.customer_name, p.name, '')) like :pattern escape '\\')";
            p.addValue("pattern", pattern);
        }
        return jdbc.query(INVOICE_SELECT + match + " order by i.doc_date desc, i.id desc limit :limit", p,
                SalesReturnStore::invoice);
    }

    /** One posted invoice of the given branches; empty for any other id (also another tenant's). */
    public Optional<InvoiceRef> invoice(UUID tenantId, UUID invoiceId, Collection<UUID> branchIds) {
        return jdbc.query(INVOICE_SELECT + " and i.id = :id",
                tenant(tenantId).addValue("branchIds", branchIds).addValue("id", invoiceId),
                SalesReturnStore::invoice).stream().findFirst();
    }

    public List<InvoiceLine> invoiceLines(UUID tenantId, UUID invoiceId) {
        return jdbc.query("""
                select l.id, l.line_no, l.item_id, l.item_name, l.batch_id, l.batch_no, l.expiry_date, l.qty, l.rate,
                       l.gst_rate, l.taxable, l.cgst, l.sgst, l.igst, l.line_total,
                       (select coalesce(sum(rl.qty), 0)
                          from sales_return_line rl
                          join sales_return r on r.id = rl.return_id and r.tenant_id = rl.tenant_id
                         where rl.tenant_id = l.tenant_id and rl.sales_line_id = l.id
                           and r.status in ('DRAFT', 'POSTED')) as returned_qty
                  from sales_line l
                 where l.tenant_id = :tenantId and l.invoice_id = :invoiceId order by l.line_no""",
                tenant(tenantId).addValue("invoiceId", invoiceId),
                (rs, n) -> new InvoiceLine(rs.getObject("id", UUID.class), rs.getInt("line_no"),
                        rs.getObject("item_id", UUID.class), rs.getString("item_name"),
                        rs.getObject("batch_id", UUID.class), rs.getString("batch_no"),
                        rs.getObject("expiry_date", LocalDate.class), rs.getBigDecimal("qty"),
                        rs.getBigDecimal("rate"), rs.getBigDecimal("gst_rate"), rs.getBigDecimal("taxable"),
                        rs.getBigDecimal("cgst"), rs.getBigDecimal("sgst"), rs.getBigDecimal("igst"),
                        rs.getBigDecimal("line_total"), rs.getBigDecimal("returned_qty")));
    }

    private static InvoiceRef invoice(ResultSet rs, int n) throws SQLException {
        return new InvoiceRef(rs.getObject("id", UUID.class), rs.getString("doc_no"),
                rs.getObject("doc_date", LocalDate.class), rs.getObject("party_id", UUID.class),
                rs.getString("customer_name"), rs.getObject("branch_id", UUID.class), rs.getString("branch_name"),
                rs.getBigDecimal("grand_total"));
    }

    public boolean branchExists(UUID tenantId, UUID branchId) {
        return exists("select 1 from branch where tenant_id = :tenantId and id = :id", tenantId, branchId);
    }

    /** A customer or retailer of the tenant (a supplier or doctor is not someone goods come back from). */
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
            c.add("r.status = :status");
            p.addValue("status", f.status());
        }
        if (f.partyId() != null) {
            c.add("r.party_id = :partyId");
            p.addValue("partyId", f.partyId());
        }
        if (f.branchId() != null) {
            c.add("r.branch_id = :branchId");
            p.addValue("branchId", f.branchId());
        }
        if (f.reason() != null) {
            c.add("r.reason_code = :reason");
            p.addValue("reason", f.reason());
        }
        if (f.pattern() != null) {
            c.add("(lower(r.return_no) like :pattern escape '\\' or lower(coalesce(r.customer_name, p.name)) "
                    + "like :pattern escape '\\' or lower(si.doc_no) like :pattern escape '\\')");
            p.addValue("pattern", f.pattern());
        }
        if (f.from() != null) {
            c.add("r.return_date >= :from");
            p.addValue("from", f.from());
        }
        if (f.to() != null) {
            c.add("r.return_date <= :to");
            p.addValue("to", f.to());
        }
        return c.isEmpty() ? "" : " and " + String.join(" and ", c);
    }

    private static Header header(ResultSet rs, int n) throws SQLException {
        java.sql.Date invoiceDate = rs.getDate("sales_invoice_date");
        return new Header(rs.getObject("id", UUID.class), rs.getObject("branch_id", UUID.class),
                rs.getString("branch_name"), rs.getObject("fy_id", UUID.class), rs.getString("return_no"),
                rs.getDate("return_date").toLocalDate(), rs.getObject("party_id", UUID.class),
                rs.getString("customer_name"), rs.getObject("sales_invoice_id", UUID.class),
                rs.getString("sales_invoice_no"), invoiceDate == null ? null : invoiceDate.toLocalDate(),
                rs.getString("reason_code"), rs.getString("reason_label"), rs.getString("notes"),
                rs.getString("status"), rs.getBigDecimal("taxable_total"), rs.getBigDecimal("cgst_total"),
                rs.getBigDecimal("sgst_total"), rs.getBigDecimal("igst_total"), rs.getBigDecimal("cess_total"),
                rs.getBigDecimal("round_off"), rs.getBigDecimal("grand_total"), instant(rs, "posted_at"),
                instant(rs, "cancelled_at"), rs.getString("cancel_reason"), instant(rs, "created_at"),
                rs.getLong("version"), rs.getInt("line_count"), rs.getBoolean("no_bill"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }
}
