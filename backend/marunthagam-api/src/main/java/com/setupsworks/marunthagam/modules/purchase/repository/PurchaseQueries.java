package com.setupsworks.marunthagam.modules.purchase.repository;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory.ItemTotalRow;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory.PurchaseInvoiceRow;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory.RegisterFilter;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory.SupplierTotalRow;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory.RegisterRow;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory.PurchaseItemRow;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory.Totals;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Read side of the purchase history: plain JDBC, every value a bound parameter, only fixed clause text is joined.
 * Runs under the caller's RLS tenant and filters on {@code tenant_id} as well so the tenant indexes are used.
 * Tax is cgst + sgst + igst + cess on the header (the invoice's own snapshot, never recomputed).
 */
@Repository
public class PurchaseQueries {

    private static final String TAX = "(i.cgst_total + i.sgst_total + i.igst_total + i.cess_total)";

    private final NamedParameterJdbcTemplate jdbc;

    PurchaseQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Totals totals(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to) {
        MapSqlParameterSource p = params(tenantId, supplierId, from, to);
        return jdbc.queryForObject("""
                select count(*) as n, coalesce(sum(i.taxable_total), 0) as taxable,
                       coalesce(sum(""" + TAX + """
                       ), 0) as tax, coalesce(sum(i.discount_total), 0) as discount,
                       coalesce(sum(i.grand_total), 0) as grand
                  from purchase_invoice i
                 where i.tenant_id = :tenantId and i.party_id = :supplierId and i.status = 'POSTED'
                   and (cast(:from as date) is null or i.doc_date >= :from)
                   and (cast(:to as date) is null or i.doc_date <= :to)""", p,
                (rs, n) -> new Totals(rs.getLong("n"), rs.getBigDecimal("taxable"), rs.getBigDecimal("tax"),
                        rs.getBigDecimal("discount"), rs.getBigDecimal("grand")));
    }

    public long countInvoices(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to, String status) {
        MapSqlParameterSource p = params(tenantId, supplierId, from, to).addValue("status", status);
        Long n = jdbc.queryForObject("select count(*) from purchase_invoice i where " + INVOICE_WHERE, p, Long.class);
        return n == null ? 0 : n;
    }

    private static final String INVOICE_WHERE = """
            i.tenant_id = :tenantId and i.party_id = :supplierId and i.status in ('POSTED', 'REVERSED')
               and (cast(:status as text) is null or i.status = :status)
               and (cast(:from as date) is null or i.doc_date >= :from)
               and (cast(:to as date) is null or i.doc_date <= :to)""";

    /** Newest invoice date first; ties by id so pages never overlap. */
    public List<PurchaseInvoiceRow> invoices(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to, String status,
            int offset, int limit) {
        MapSqlParameterSource p = params(tenantId, supplierId, from, to).addValue("status", status)
                .addValue("offset", offset).addValue("limit", limit);
        return jdbc.query("""
                select i.id, i.doc_no, i.doc_date, i.supplier_invoice_no, i.supplier_invoice_date, i.status,
                       b.name as branch_name,
                       (select count(*) from purchase_line l where l.tenant_id = i.tenant_id
                           and l.invoice_id = i.id) as line_count,
                       i.taxable_total, """ + TAX + """
                        as tax, i.grand_total
                  from purchase_invoice i
                  join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
                 where """ + " " + INVOICE_WHERE + " order by i.doc_date desc, i.id desc offset :offset limit :limit", p,
                (rs, n) -> new PurchaseInvoiceRow(rs.getObject("id", UUID.class), rs.getString("doc_no"),
                        rs.getObject("doc_date", LocalDate.class), rs.getString("supplier_invoice_no"),
                        rs.getObject("supplier_invoice_date", LocalDate.class), rs.getString("status"),
                        rs.getString("branch_name"), rs.getInt("line_count"), rs.getBigDecimal("taxable_total"),
                        rs.getBigDecimal("tax"), rs.getBigDecimal("grand_total")));
    }

    private static final String ITEM_FROM = """
              from purchase_line l
              join purchase_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
              join item m on m.id = l.item_id and m.tenant_id = l.tenant_id
             where l.tenant_id = :tenantId and i.party_id = :supplierId and i.status = 'POSTED'
               and (cast(:from as date) is null or i.doc_date >= :from)
               and (cast(:to as date) is null or i.doc_date <= :to)""";

    public long countItems(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to) {
        Long n = jdbc.queryForObject("select count(distinct l.item_id) " + ITEM_FROM,
                params(tenantId, supplierId, from, to), Long.class);
        return n == null ? 0 : n;
    }

    public List<PurchaseItemRow> items(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to, int offset, int limit) {
        MapSqlParameterSource p = params(tenantId, supplierId, from, to).addValue("offset", offset)
                .addValue("limit", limit);
        return jdbc.query("""
                select m.id, m.code, m.name, sum(l.qty) as qty, sum(l.free_qty) as free_qty,
                       count(distinct l.invoice_id) as invoices, sum(l.taxable) as taxable,
                       sum(l.cgst + l.sgst + l.igst) as tax, sum(l.line_total) as total,
                       max(i.doc_date) as last_date
                """ + ITEM_FROM + """

                 group by m.id, m.code, m.name
                 order by sum(l.taxable) desc, lower(m.name), m.id offset :offset limit :limit""", p,
                (rs, n) -> new PurchaseItemRow(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                        rs.getBigDecimal("qty"), rs.getBigDecimal("free_qty"), rs.getLong("invoices"),
                        rs.getBigDecimal("taxable"), rs.getBigDecimal("tax"), rs.getBigDecimal("total"),
                        rs.getObject("last_date", LocalDate.class)));
    }

    // ------------------------------------------------------------ tenant-wide register (all suppliers)

    /** Posted invoices matching the filter (reversed ones never count). A REVERSED status filter therefore sums to 0. */
    public Totals registerTotals(UUID tenantId, RegisterFilter f) {
        MapSqlParameterSource p = registerParams(tenantId, f);
        return jdbc.queryForObject("""
                select count(*) as n, coalesce(sum(i.taxable_total), 0) as taxable,
                       coalesce(sum(""" + TAX + """
                       ), 0) as tax, coalesce(sum(i.discount_total), 0) as discount,
                       coalesce(sum(i.grand_total), 0) as grand
                  from purchase_invoice i
                  join party s on s.id = i.party_id and s.tenant_id = i.tenant_id
                 where """ + " " + registerWhere(f) + " and i.status = 'POSTED'", p,
                (rs, n) -> new Totals(rs.getLong("n"), rs.getBigDecimal("taxable"), rs.getBigDecimal("tax"),
                        rs.getBigDecimal("discount"), rs.getBigDecimal("grand")));
    }

    public long registerCount(UUID tenantId, RegisterFilter f) {
        Long n = jdbc.queryForObject("""
                select count(*) from purchase_invoice i
                  join party s on s.id = i.party_id and s.tenant_id = i.tenant_id
                 where """ + " " + registerWhere(f), registerParams(tenantId, f), Long.class);
        return n == null ? 0 : n;
    }

    /** Newest invoice date first; ties by id so pages never overlap. */
    public List<RegisterRow> register(UUID tenantId, RegisterFilter f, int offset, int limit) {
        MapSqlParameterSource p = registerParams(tenantId, f).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query("""
                select i.id, i.doc_no, i.doc_date, i.party_id, s.name as supplier_name, i.supplier_invoice_no,
                       i.supplier_invoice_date, i.status, b.name as branch_name,
                       (select count(*) from purchase_line l where l.tenant_id = i.tenant_id
                           and l.invoice_id = i.id) as line_count,
                       i.taxable_total, """ + TAX + """
                        as tax, i.discount_total, i.grand_total
                  from purchase_invoice i
                  join party s on s.id = i.party_id and s.tenant_id = i.tenant_id
                  join branch b on b.id = i.branch_id and b.tenant_id = i.tenant_id
                 where """ + " " + registerWhere(f) + " order by i.doc_date desc, i.id desc offset :offset limit :limit", p,
                (rs, n) -> new RegisterRow(rs.getObject("id", UUID.class), rs.getString("doc_no"),
                        rs.getObject("doc_date", LocalDate.class), rs.getObject("party_id", UUID.class),
                        rs.getString("supplier_name"), rs.getString("supplier_invoice_no"),
                        rs.getObject("supplier_invoice_date", LocalDate.class), rs.getString("status"),
                        rs.getString("branch_name"), rs.getInt("line_count"), rs.getBigDecimal("taxable_total"),
                        rs.getBigDecimal("tax"), rs.getBigDecimal("discount_total"), rs.getBigDecimal("grand_total")));
    }

    /** Fixed clause text only; every value is a bound parameter. */
    private static String registerWhere(RegisterFilter f) {
        List<String> c = new ArrayList<>();
        c.add("i.tenant_id = :tenantId and i.status in ('POSTED', 'REVERSED')");
        c.add("(cast(:supplierId as uuid) is null or i.party_id = :supplierId)");
        c.add("(cast(:branchId as uuid) is null or i.branch_id = :branchId)");
        c.add("(cast(:status as text) is null or i.status = :status)");
        c.add("(cast(:from as date) is null or i.doc_date >= :from)");
        c.add("(cast(:to as date) is null or i.doc_date <= :to)");
        c.add("(cast(:pattern as text) is null or lower(i.doc_no) like :pattern escape '\\'"
                + " or lower(i.supplier_invoice_no) like :pattern escape '\\'"
                + " or lower(s.name) like :pattern escape '\\')");
        return String.join(" and ", c);
    }

    private static MapSqlParameterSource registerParams(UUID tenantId, RegisterFilter f) {
        String q = f.q();
        return new MapSqlParameterSource().addValue("tenantId", tenantId)
                .addValue("supplierId", f.supplierId(), java.sql.Types.OTHER)
                .addValue("branchId", f.branchId(), java.sql.Types.OTHER).addValue("status", f.status())
                .addValue("from", f.from() == null ? null : Date.valueOf(f.from()), java.sql.Types.DATE)
                .addValue("to", f.to() == null ? null : Date.valueOf(f.to()), java.sql.Types.DATE)
                .addValue("pattern", q == null ? null : "%" + q.toLowerCase(Locale.ROOT).replace("\\", "\\\\")
                        .replace("%", "\\%").replace("_", "\\_") + "%");
    }

    // ------------------------------------------------------------ tenant-wide item-wise (posted only)

    private static final String ALL_ITEM_FROM = """
              from purchase_line l
              join purchase_invoice i on i.id = l.invoice_id and i.tenant_id = l.tenant_id
              join item m on m.id = l.item_id and m.tenant_id = l.tenant_id
             where l.tenant_id = :tenantId and i.status = 'POSTED'
               and (cast(:supplierId as uuid) is null or i.party_id = :supplierId)
               and (cast(:branchId as uuid) is null or i.branch_id = :branchId)
               and (cast(:from as date) is null or i.doc_date >= :from)
               and (cast(:to as date) is null or i.doc_date <= :to)""";

    public long itemTotalsCount(UUID tenantId, RegisterFilter f) {
        Long n = jdbc.queryForObject("select count(distinct l.item_id) " + ALL_ITEM_FROM,
                registerParams(tenantId, f), Long.class);
        return n == null ? 0 : n;
    }

    /** Biggest taxable amount first, then name; ties by id so pages never overlap. */
    public List<ItemTotalRow> itemTotals(UUID tenantId, RegisterFilter f, int offset, int limit) {
        MapSqlParameterSource p = registerParams(tenantId, f).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query("""
                select m.id, m.code, m.name, sum(l.qty) as qty, sum(l.free_qty) as free_qty,
                       count(distinct l.invoice_id) as invoices, sum(l.taxable) as taxable
                """ + ALL_ITEM_FROM + """

                 group by m.id, m.code, m.name
                 order by sum(l.taxable) desc, lower(m.name), m.id offset :offset limit :limit""", p,
                (rs, n) -> new ItemTotalRow(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                        rs.getBigDecimal("qty"), rs.getBigDecimal("free_qty"), rs.getLong("invoices"),
                        rs.getBigDecimal("taxable")));
    }

    // ------------------------------------------------------------ tenant-wide supplier-wise (posted only)

    private static final String ALL_SUPPLIER_FROM = """
              from purchase_invoice i
              join party s on s.id = i.party_id and s.tenant_id = i.tenant_id
             where i.tenant_id = :tenantId and i.status = 'POSTED'
               and (cast(:supplierId as uuid) is null or i.party_id = :supplierId)
               and (cast(:branchId as uuid) is null or i.branch_id = :branchId)
               and (cast(:from as date) is null or i.doc_date >= :from)
               and (cast(:to as date) is null or i.doc_date <= :to)""";

    public long supplierTotalsCount(UUID tenantId, RegisterFilter f) {
        Long n = jdbc.queryForObject("select count(distinct i.party_id) " + ALL_SUPPLIER_FROM,
                registerParams(tenantId, f), Long.class);
        return n == null ? 0 : n;
    }

    /** Biggest grand total first, then name; ties by id so pages never overlap. */
    public List<SupplierTotalRow> supplierTotals(UUID tenantId, RegisterFilter f, int offset, int limit) {
        MapSqlParameterSource p = registerParams(tenantId, f).addValue("offset", offset).addValue("limit", limit);
        return jdbc.query("""
                select s.id, s.name, count(*) as invoices, sum(i.taxable_total) as taxable,
                       sum(""" + TAX + """
                       ) as tax, sum(i.grand_total) as grand, max(i.doc_date) as last_date
                """ + ALL_SUPPLIER_FROM + """

                 group by s.id, s.name
                 order by sum(i.grand_total) desc, lower(s.name), s.id offset :offset limit :limit""", p,
                (rs, n) -> new SupplierTotalRow(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getLong("invoices"), rs.getBigDecimal("taxable"), rs.getBigDecimal("tax"),
                        rs.getBigDecimal("grand"), rs.getObject("last_date", LocalDate.class)));
    }

    private static MapSqlParameterSource params(UUID tenantId, UUID supplierId, LocalDate from, LocalDate to) {
        return new MapSqlParameterSource().addValue("tenantId", tenantId).addValue("supplierId", supplierId)
                .addValue("from", from == null ? null : Date.valueOf(from), java.sql.Types.DATE)
                .addValue("to", to == null ? null : Date.valueOf(to), java.sql.Types.DATE);
    }
}
