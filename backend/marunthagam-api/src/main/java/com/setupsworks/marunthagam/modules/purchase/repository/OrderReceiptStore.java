package com.setupsworks.marunthagam.modules.purchase.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Open order lines and what goods received notes have received against them (PUR-19). */
@Repository
public class OrderReceiptStore {

    public record OpenLine(UUID orderLineId, UUID orderId, String orderNo, LocalDate orderDate, LocalDate expectedDate,
            UUID supplierId, String supplierName, UUID branchId, String branchName, UUID itemId, String itemCode,
            String itemName, BigDecimal orderedQty, BigDecimal receivedQty, BigDecimal pendingQty, BigDecimal rate) {
    }

    public record OrderHead(UUID id, String docNo, UUID supplierId, UUID branchId, String status) {
    }

    public record OrderRef(UUID id, String docNo) {
    }

    /** Null means "any"; {@code orderIds} empty means any order. */
    public record Filter(UUID supplierId, UUID branchId, String pattern, Collection<UUID> orderIds) {
    }

    /** Only issued orders, and only lines with something still to come; cancelled notes don't count. */
    private static final String OPEN = """
             from purchase_order_line l
             join purchase_order o on o.id = l.order_id and o.tenant_id = l.tenant_id
             join party p on p.id = o.party_id and p.tenant_id = o.tenant_id
             join branch b on b.id = o.branch_id and b.tenant_id = o.tenant_id
             join item i on i.id = l.item_id
             left join lateral (
                 select coalesce(sum(a.qty), 0) as qty
                   from goods_receipt_order_alloc a
                   join goods_receipt g on g.id = a.receipt_id and g.tenant_id = a.tenant_id
                  where a.tenant_id = l.tenant_id and a.order_line_id = l.id and g.status <> 'CANCELLED') r on true
            where l.tenant_id = :tenantId and o.status = 'ISSUED' and l.qty > r.qty""";

    private static final String COLUMNS = """
            select l.id as order_line_id, o.id as order_id, o.doc_no, o.doc_date, o.expected_date, o.party_id,
                   p.name as supplier_name, o.branch_id, b.name as branch_name, l.item_id, i.code as item_code,
                   i.name as item_name, l.qty as ordered_qty, r.qty as received_qty, l.qty - r.qty as pending_qty,
                   l.rate""";

    private final NamedParameterJdbcTemplate jdbc;

    OrderReceiptStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long count(UUID tenantId, Filter f) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId);
        Long n = jdbc.queryForObject("select count(*)" + OPEN + filter(f, p), p, Long.class);
        return n == null ? 0 : n;
    }

    /** Issued orders with at least one line still to come. */
    public long openOrders(UUID tenantId) {
        Long n = jdbc.queryForObject("select count(distinct o.id)" + OPEN, new MapSqlParameterSource("tenantId", tenantId), Long.class);
        return n == null ? 0 : n;
    }

    /** Grouped for reading: supplier, then the oldest order first, then the order's own line order. */
    public List<OpenLine> page(UUID tenantId, Filter f, int offset, int limit) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("offset", offset)
                .addValue("limit", limit);
        return jdbc.query(COLUMNS + OPEN + filter(f, p)
                + " order by lower(p.name), o.party_id, o.doc_date, o.doc_no, o.id, l.line_no offset :offset limit :limit",
                p, (rs, n) -> openLine(rs));
    }

    /** Every open line of these orders, oldest order first (the order allocation fills them in). */
    public List<OpenLine> openLines(UUID tenantId, Collection<UUID> orderIds) {
        MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("orderIds", orderIds);
        return jdbc.query(COLUMNS + OPEN + " and o.id in (:orderIds) order by o.doc_date, o.doc_no, o.id, l.line_no", p,
                (rs, n) -> openLine(rs));
    }

    /** Locks the orders (in id order, so two receipts can't deadlock) until the note is saved. */
    public List<OrderHead> lockOrders(UUID tenantId, Collection<UUID> orderIds) {
        return jdbc.query("select id, doc_no, party_id, branch_id, status from purchase_order "
                + "where tenant_id = :tenantId and id in (:orderIds) order by id for update",
                new MapSqlParameterSource("tenantId", tenantId).addValue("orderIds", orderIds),
                (rs, n) -> new OrderHead(rs.getObject("id", UUID.class), rs.getString("doc_no"),
                        rs.getObject("party_id", UUID.class), rs.getObject("branch_id", UUID.class),
                        rs.getString("status")));
    }

    public void insertShare(UUID tenantId, UUID receiptId, int receiptLineNo, UUID orderId, UUID orderLineId,
            BigDecimal qty, UUID userId, Instant now) {
        jdbc.update("""
                insert into goods_receipt_order_alloc (id, tenant_id, receipt_id, receipt_line_id, order_id,
                                                       order_line_id, qty, created_at, created_by, updated_at, updated_by)
                select :id, :tenantId, :receiptId, gl.id, :orderId, :orderLineId, :qty, :now, :userId, :now, :userId
                  from goods_receipt_line gl
                 where gl.tenant_id = :tenantId and gl.receipt_id = :receiptId and gl.line_no = :lineNo""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", Uuids.v7())
                        .addValue("receiptId", receiptId).addValue("lineNo", receiptLineNo).addValue("orderId", orderId)
                        .addValue("orderLineId", orderLineId).addValue("qty", qty)
                        .addValue("now", Timestamp.from(now)).addValue("userId", userId));
    }

    /** Takes back what a note counted against its orders (before the note is changed). */
    public void deleteShares(UUID tenantId, UUID receiptId) {
        jdbc.update("delete from goods_receipt_order_alloc where tenant_id = :tenantId and receipt_id = :receiptId",
                new MapSqlParameterSource("tenantId", tenantId).addValue("receiptId", receiptId));
    }

    /** The orders a note received goods against, oldest first. */
    public List<OrderRef> ordersOf(UUID tenantId, UUID receiptId) {
        return jdbc.query("""
                select o.id, o.doc_no from purchase_order o
                 where o.tenant_id = :tenantId and exists (select 1 from goods_receipt_order_alloc a
                        where a.tenant_id = :tenantId and a.receipt_id = :receiptId and a.order_id = o.id)
                 order by o.doc_date, o.doc_no, o.id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("receiptId", receiptId),
                (rs, n) -> new OrderRef(rs.getObject("id", UUID.class), rs.getString("doc_no")));
    }

    private static String filter(Filter f, MapSqlParameterSource p) {
        StringBuilder sql = new StringBuilder();
        if (f.supplierId() != null) {
            sql.append(" and o.party_id = :supplierId");
            p.addValue("supplierId", f.supplierId());
        }
        if (f.branchId() != null) {
            sql.append(" and o.branch_id = :branchId");
            p.addValue("branchId", f.branchId());
        }
        if (f.pattern() != null) {
            sql.append(" and (lower(i.name) like :pattern escape '\\' or lower(i.code) like :pattern escape '\\'"
                    + " or lower(o.doc_no) like :pattern escape '\\')");
            p.addValue("pattern", f.pattern());
        }
        if (f.orderIds() != null && !f.orderIds().isEmpty()) {
            sql.append(" and o.id in (:orderIds)");
            p.addValue("orderIds", f.orderIds());
        }
        return sql.toString();
    }

    private static OpenLine openLine(ResultSet rs) throws SQLException {
        return new OpenLine(rs.getObject("order_line_id", UUID.class), rs.getObject("order_id", UUID.class),
                rs.getString("doc_no"), rs.getObject("doc_date", LocalDate.class),
                rs.getObject("expected_date", LocalDate.class), rs.getObject("party_id", UUID.class),
                rs.getString("supplier_name"), rs.getObject("branch_id", UUID.class), rs.getString("branch_name"),
                rs.getObject("item_id", UUID.class), rs.getString("item_code"), rs.getString("item_name"),
                rs.getBigDecimal("ordered_qty"), rs.getBigDecimal("received_qty"), rs.getBigDecimal("pending_qty"),
                rs.getBigDecimal("rate"));
    }
}
