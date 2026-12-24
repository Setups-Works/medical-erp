package com.setupsworks.marunthagam.modules.sales.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Order fulfilment (WHS-02): what is still pending on confirmed orders, from the live invoice lines that name an order line. Every statement names the tenant. */
@Repository
public class OrderFulfilmentStore {

    public record PendingOrder(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName, String customerName, long lines, long pendingLines, BigDecimal ordered, BigDecimal invoiced, long version) {
    }

    public record Line(UUID id, int lineNo, UUID itemId, String itemCode, String itemName, BigDecimal qty, BigDecimal freeQty, BigDecimal rate, BigDecimal discountPct, BigDecimal invoicedQty,
            BigDecimal invoicedFree) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    OrderFulfilmentStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final String INV = "(select coalesce(sum(sl.qty), 0) from sales_line sl join sales_invoice si on si.id = sl.invoice_id and si.tenant_id = sl.tenant_id "
            + "where sl.tenant_id = ol.tenant_id and sl.order_line_id = ol.id and si.status <> 'CANCELLED' and sl.order_free = %s)";

    private static final String BASE = "from sales_order o join sales_order_line ol on ol.order_id = o.id and ol.tenant_id = o.tenant_id join branch br on br.id = o.branch_id and br.tenant_id = o.tenant_id "
            + "join party p on p.id = o.party_id and p.tenant_id = o.tenant_id where o.tenant_id = :t and o.status = 'CONFIRMED' and o.branch_id in (:branches)";

    private static String filter(UUID customerId, String like, MapSqlParameterSource p) {
        StringBuilder w = new StringBuilder();
        if (customerId != null) {
            w.append(" and o.party_id = :customer");
            p.addValue("customer", customerId);
        }
        if (like != null) {
            w.append(" and (lower(o.doc_no) like :like escape '\\' or lower(p.name) like :like escape '\\')");
            p.addValue("like", like);
        }
        return w.toString();
    }

    private static final String ROW = "with rows as (select o.id, o.doc_no, o.doc_date, o.branch_id, br.name as branch_name, p.name as customer_name, o.created_at, o.version, ol.id as line_id, ol.qty + ol.free_qty as ordered, "
            + INV.formatted("false") + " + " + INV.formatted("true") + " as invoiced " + BASE + "%s), "
            + "agg as (select id, doc_no, doc_date, branch_id, branch_name, customer_name, created_at, version, count(*) as lines, count(*) filter (where ordered > invoiced) as pending_lines, sum(ordered) as ordered, sum(invoiced) as invoiced from rows group by id, doc_no, doc_date, branch_id, branch_name, customer_name, created_at, version having count(*) filter (where ordered > invoiced) > 0) ";

    public long count(UUID tenantId, Collection<UUID> branches, UUID customerId, String like) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("branches", branches.isEmpty() ? List.of(new UUID(0, 0)) : branches);
        String w = filter(customerId, like, p);
        Long n = jdbc.queryForObject(ROW.formatted(w) + "select count(*) from agg", p, Long.class);
        return n == null ? 0 : n;
    }

    /** Oldest order first: the one that has waited longest is picked first. */
    public List<PendingOrder> page(UUID tenantId, Collection<UUID> branches, UUID customerId, String like, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("t", tenantId).addValue("branches", branches.isEmpty() ? List.of(new UUID(0, 0)) : branches).addValue("offset", offset).addValue("limit", limit);
        String w = filter(customerId, like, p);
        return jdbc.query(ROW.formatted(w) + "select * from agg order by doc_date, created_at, id offset :offset limit :limit", p,
                (rs, n) -> new PendingOrder(rs.getObject("id", UUID.class), rs.getString("doc_no"), rs.getDate("doc_date").toLocalDate(), rs.getObject("branch_id", UUID.class), rs.getString("branch_name"),
                        rs.getString("customer_name"), rs.getLong("lines"), rs.getLong("pending_lines"), rs.getBigDecimal("ordered"), rs.getBigDecimal("invoiced"), rs.getLong("version")));
    }

    public List<Line> lines(UUID tenantId, UUID orderId) {
        return jdbc.query("select ol.id, ol.line_no, ol.item_id, i.code, i.name, ol.qty, ol.free_qty, ol.rate, ol.discount_pct, " + INV.formatted("false") + " as inv, " + INV.formatted("true")
                + " as inv_free from sales_order_line ol join item i on i.id = ol.item_id where ol.tenant_id = :t and ol.order_id = :o order by ol.line_no", new MapSqlParameterSource("t", tenantId).addValue("o", orderId),
                (rs, n) -> new Line(rs.getObject(1, UUID.class), rs.getInt(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getBigDecimal(8),
                        rs.getBigDecimal(9), rs.getBigDecimal("inv"), rs.getBigDecimal("inv_free")));
    }

    /** Links a freshly created invoice to the order and its lines, in line order (lineNo -> order line, free flag). */
    public void link(UUID tenantId, UUID invoiceId, UUID orderId, List<UUID> orderLineByLineNo, List<Boolean> freeByLineNo) {
        jdbc.update("update sales_invoice set sales_order_id = :o where tenant_id = :t and id = :i", new MapSqlParameterSource("t", tenantId).addValue("o", orderId).addValue("i", invoiceId));
        for (int n = 0; n < orderLineByLineNo.size(); n++) {
            jdbc.update("update sales_line set order_line_id = :ol, order_free = :f where tenant_id = :t and invoice_id = :i and line_no = :n",
                    new MapSqlParameterSource("t", tenantId).addValue("i", invoiceId).addValue("n", n + 1).addValue("ol", orderLineByLineNo.get(n)).addValue("f", freeByLineNo.get(n)));
        }
    }
}
