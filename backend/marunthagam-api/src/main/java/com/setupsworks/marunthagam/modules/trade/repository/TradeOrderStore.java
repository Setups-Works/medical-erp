package com.setupsworks.marunthagam.modules.trade.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import com.setupsworks.marunthagam.common.persistence.Uuids;

/** {@code trade_order} and its lines. The retailer owns the row; the distributor may see it and answer it. */
@Repository
public class TradeOrderStore {

    private static final String SELECT = """
            select o.*, c.distributor_name, (select count(*) from trade_order_line l where l.order_id = o.id) as line_count
              from trade_order o join trade_connection c on c.id = o.connection_id where o.tenant_id = :t""";

    private final NamedParameterJdbcTemplate jdbc;

    TradeOrderStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Row(UUID id, UUID distributorId, UUID connectionId, String distributorName, UUID purchaseOrderId,
            String purchaseOrderNo, String salesOrderNo, UUID salesOrderId, String status, String waitingFor,
            String reason, String notes, LocalDate expectedDate, BigDecimal total, int lineCount, Instant sentAt,
            Instant answeredAt, Instant createdAt) {
    }

    public record Line(UUID itemId, String itemName, UUID distributorItemId, String distributorCode, String distributorName,
            String hsnCode, BigDecimal gstRate, BigDecimal qty, BigDecimal freeQty, BigDecimal rate,
            BigDecimal discountPct, BigDecimal netRate, BigDecimal amount) {
    }

    public void insert(UUID id, UUID tenantId, UUID distributorId, UUID connectionId, UUID purchaseOrderId,
            String purchaseOrderNo, String notes, LocalDate expectedDate, BigDecimal total, UUID key, List<Line> lines,
            UUID userId, Instant now) {
        jdbc.update("""
                insert into trade_order (id, tenant_id, distributor_tenant_id, connection_id, purchase_order_id,
                                         purchase_order_no, notes, expected_date, total, idempotency_key,
                                         created_at, created_by, updated_at, updated_by)
                values (:id, :t, :d, :c, :po, :poNo, :notes, :expected, :total, :key, :now, :by, :now, :by)""",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("d", distributorId)
                        .addValue("c", connectionId).addValue("po", purchaseOrderId).addValue("poNo", purchaseOrderNo)
                        .addValue("notes", notes).addValue("expected", expectedDate).addValue("total", total)
                        .addValue("key", key).addValue("by", userId).addValue("now", Timestamp.from(now)));
        int no = 0;
        MapSqlParameterSource[] rows = new MapSqlParameterSource[lines.size()];
        for (Line l : lines) {
            rows[no] = new MapSqlParameterSource("id", Uuids.v7()).addValue("t", tenantId).addValue("o", id)
                    .addValue("no", no + 1).addValue("item", l.itemId()).addValue("name", l.itemName())
                    .addValue("theirs", l.distributorItemId()).addValue("code", l.distributorCode())
                    .addValue("theirName", l.distributorName()).addValue("hsn", l.hsnCode()).addValue("gst", l.gstRate())
                    .addValue("qty", l.qty()).addValue("free", l.freeQty()).addValue("rate", l.rate())
                    .addValue("disc", l.discountPct()).addValue("net", l.netRate()).addValue("amount", l.amount())
                    .addValue("by", userId).addValue("now", Timestamp.from(now));
            no++;
        }
        jdbc.batchUpdate("""
                insert into trade_order_line (id, tenant_id, order_id, line_no, item_id, item_name, distributor_item_id,
                       distributor_code, distributor_name, hsn_code, gst_rate, qty, free_qty, rate, discount_pct,
                       net_rate, amount, created_at, created_by)
                values (:id, :t, :o, :no, :item, :name, :theirs, :code, :theirName, :hsn, :gst, :qty, :free, :rate,
                        :disc, :net, :amount, :now, :by)""", rows);
    }

    public long count(UUID tenantId, String status) {
        Long n = jdbc.queryForObject("select count(*) from trade_order where tenant_id = :t and (cast(:s as varchar) is null or status = :s)",
                new MapSqlParameterSource("t", tenantId).addValue("s", status), Long.class);
        return n == null ? 0 : n;
    }

    public List<Row> page(UUID tenantId, String status, long offset, int limit) {
        return jdbc.query(SELECT + " and (cast(:s as varchar) is null or o.status = :s) order by o.created_at desc, o.id desc offset :o limit :l",
                new MapSqlParameterSource("t", tenantId).addValue("s", status).addValue("o", offset).addValue("l", limit),
                TradeOrderStore::row);
    }

    public Optional<Row> find(UUID tenantId, UUID id) {
        return jdbc.query(SELECT + " and o.id = :id", new MapSqlParameterSource("t", tenantId).addValue("id", id),
                TradeOrderStore::row).stream().findFirst();
    }

    public Optional<Row> findByKey(UUID tenantId, UUID key) {
        return jdbc.query(SELECT + " and o.idempotency_key = :k", new MapSqlParameterSource("t", tenantId).addValue("k", key),
                TradeOrderStore::row).stream().findFirst();
    }

    public Optional<Row> findByPurchaseOrder(UUID tenantId, UUID purchaseOrderId) {
        return jdbc.query(SELECT + " and o.purchase_order_id = :p", new MapSqlParameterSource("t", tenantId)
                .addValue("p", purchaseOrderId), TradeOrderStore::row).stream().findFirst();
    }

    public List<Line> lines(UUID tenantId, UUID orderId) {
        return jdbc.query("select * from trade_order_line where tenant_id = :t and order_id = :o order by line_no",
                new MapSqlParameterSource("t", tenantId).addValue("o", orderId),
                (rs, n) -> new Line(rs.getObject("item_id", UUID.class), rs.getString("item_name"),
                        rs.getObject("distributor_item_id", UUID.class), rs.getString("distributor_code"),
                        rs.getString("distributor_name"), rs.getString("hsn_code"), rs.getBigDecimal("gst_rate"),
                        rs.getBigDecimal("qty"), rs.getBigDecimal("free_qty"), rs.getBigDecimal("rate"),
                        rs.getBigDecimal("discount_pct"), rs.getBigDecimal("net_rate"), rs.getBigDecimal("amount")));
    }

    public void waitFor(UUID tenantId, UUID id, String what, Instant now) {
        jdbc.update("""
                update trade_order set waiting_for = :w, updated_at = :now, version = version + 1
                 where tenant_id = :t and id = :id and status = 'WAITING'""",
                new MapSqlParameterSource("t", tenantId).addValue("id", id).addValue("w", what).addValue("now", Timestamp.from(now)));
    }

    // -------- as the distributor

    /** Locks a waiting order so that two sends, or a send and a withdrawal, can't both win. */
    public boolean lockWaiting(UUID distributorId, UUID id) {
        return !jdbc.queryForList("""
                select id from trade_order where distributor_tenant_id = :d and id = :id and status = 'WAITING'
                   for update""", new MapSqlParameterSource("d", distributorId).addValue("id", id), UUID.class).isEmpty();
    }

    public void sent(UUID distributorId, UUID id, UUID salesOrderId, String salesOrderNo, Instant now) {
        jdbc.update("""
                update trade_order set status = 'SENT', waiting_for = null, sales_order_id = :so, sales_order_no = :no,
                       sent_at = :now, updated_at = :now, version = version + 1
                 where distributor_tenant_id = :d and id = :id""",
                new MapSqlParameterSource("d", distributorId).addValue("id", id).addValue("so", salesOrderId)
                        .addValue("no", salesOrderNo).addValue("now", Timestamp.from(now)));
    }

    public void answered(UUID distributorId, UUID salesOrderId, boolean accepted, String reason, Instant now) {
        jdbc.update("""
                update trade_order set status = :s, reason = :reason, answered_at = :now, updated_at = :now,
                       version = version + 1
                 where distributor_tenant_id = :d and sales_order_id = :so and status in ('SENT', 'ACCEPTED')""",
                new MapSqlParameterSource("d", distributorId).addValue("so", salesOrderId).addValue("reason", reason)
                        .addValue("s", accepted ? "ACCEPTED" : "REFUSED").addValue("now", Timestamp.from(now)));
    }

    /** From exactly {@code from}; false when it moved on meanwhile. Works on either side. */
    public boolean withdrawn(UUID id, String from, String reason, Instant now) {
        return jdbc.update("""
                update trade_order set status = 'WITHDRAWN', waiting_for = null, reason = :reason, answered_at = :now,
                       updated_at = :now, version = version + 1 where id = :id and status = :from""",
                new MapSqlParameterSource("id", id).addValue("from", from).addValue("reason", reason)
                        .addValue("now", Timestamp.from(now))) == 1;
    }

    private static Row row(ResultSet rs, int n) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getObject("distributor_tenant_id", UUID.class),
                rs.getObject("connection_id", UUID.class), rs.getString("distributor_name"),
                rs.getObject("purchase_order_id", UUID.class), rs.getString("purchase_order_no"),
                rs.getString("sales_order_no"), rs.getObject("sales_order_id", UUID.class), rs.getString("status"),
                rs.getString("waiting_for"), rs.getString("reason"), rs.getString("notes"),
                rs.getObject("expected_date", LocalDate.class), rs.getBigDecimal("total"), rs.getInt("line_count"),
                TradeConnectionStore.instant(rs, "sent_at"), TradeConnectionStore.instant(rs, "answered_at"),
                TradeConnectionStore.instant(rs, "created_at"));
    }
}
