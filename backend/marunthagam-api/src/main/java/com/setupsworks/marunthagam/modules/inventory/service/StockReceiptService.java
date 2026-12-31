package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock;
import com.setupsworks.marunthagam.modules.inventory.api.StockReceipts;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** {@link StockReceipts}: batch, balance and the insert-only movement, always inside the document's transaction. */
@Service
class StockReceiptService implements StockReceipts {

    private static final String SOURCE = "PURCHASE_INVOICE";

    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;
    private final ProhibitedStock prohibited;

    StockReceiptService(NamedParameterJdbcTemplate jdbc, Clock clock, ProhibitedStock prohibited) {
        this.prohibited = prohibited;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<UUID> receive(UUID tenantId, UUID branchId, UUID invoiceId, List<ReceiptLine> lines, UUID userId) {
        List<ProhibitedStock.Entry> listed = prohibited.active(tenantId, lines.stream().map(ReceiptLine::itemId).distinct().toList());
        for (ReceiptLine l : lines) {
            ProhibitedStock.covering(listed, l.itemId(), l.batchNo()).ifPresent(e -> {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_ITEM_PROHIBITED",
                        e.itemName() + " " + e.reason() + ", so it can't be taken into stock. Take it off the invoice.");
            });
        }
        Timestamp now = Timestamp.from(clock.instant());
        List<UUID> batches = new ArrayList<>();
        for (ReceiptLine l : lines) {
            MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("id", Uuids.v7())
                    .addValue("branchId", branchId).addValue("itemId", l.itemId()).addValue("batchNo", l.batchNo())
                    .addValue("expiry", Date.valueOf(l.expiry())).addValue("mrp", l.mrp())
                    .addValue("ptr", l.ptr(), Types.NUMERIC).addValue("pts", l.pts(), Types.NUMERIC)
                    .addValue("selling", l.sellingRate(), Types.NUMERIC).addValue("rate", l.purchaseRate())
                    .addValue("landed", l.landedCost()).addValue("qty", l.qty()).addValue("now", now)
                    .addValue("by", userId, Types.OTHER);
            // The newest purchase sets the batch's prices; the identity columns never change.
            UUID batch = jdbc.queryForObject("""
                    insert into batch (id, tenant_id, branch_id, item_id, batch_no, expiry_date, mrp, ptr, pts,
                                       selling_rate, purchase_rate, landed_cost, created_at, created_by, updated_at,
                                       updated_by)
                    values (:id, :tenantId, :branchId, :itemId, :batchNo, :expiry, :mrp, :ptr, :pts, :selling, :rate,
                            :landed, :now, :by, :now, :by)
                    on conflict (tenant_id, branch_id, item_id, batch_no, expiry_date, mrp) do update
                       set ptr = excluded.ptr, pts = excluded.pts, selling_rate = excluded.selling_rate,
                           purchase_rate = excluded.purchase_rate, landed_cost = excluded.landed_cost,
                           updated_at = excluded.updated_at, updated_by = excluded.updated_by,
                           version = batch.version + 1
                    returning id""", p, UUID.class);
            p.addValue("batch", batch).addValue("line", l.lineId()).addValue("invoice", invoiceId)
                    .addValue("movement", Uuids.v7()).addValue("change", l.qty());
            jdbc.update("""
                    insert into stock_balance (batch_id, tenant_id, branch_id, qty, created_at, created_by, updated_at,
                                               updated_by)
                    values (:batch, :tenantId, :branchId, :qty, :now, :by, :now, :by)
                    on conflict (batch_id) do update set qty = stock_balance.qty + excluded.qty,
                           updated_at = excluded.updated_at, updated_by = excluded.updated_by,
                           version = stock_balance.version + 1""", p);
            movement(p);
            batches.add(batch);
        }
        return batches;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void reverse(UUID tenantId, UUID branchId, UUID invoiceId, UUID userId) {
        Timestamp now = Timestamp.from(clock.instant());
        record Posted(UUID batch, UUID line, BigDecimal qty) {
        }
        List<Posted> posted = jdbc.query("""
                select batch_id, source_line_id, qty_change from inventory_movement
                 where tenant_id = :tenantId and source_type = :type and source_id = :invoice and qty_change > 0
                 order by batch_id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("type", SOURCE).addValue("invoice", invoiceId),
                (rs, n) -> new Posted(rs.getObject("batch_id", UUID.class),
                        rs.getObject("source_line_id", UUID.class), rs.getBigDecimal("qty_change")));
        for (Posted m : posted) {
            MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("batch", m.batch())
                    .addValue("branchId", branchId).addValue("line", m.line()).addValue("invoice", invoiceId)
                    .addValue("movement", Uuids.v7()).addValue("change", m.qty().negate()).addValue("qty", m.qty())
                    .addValue("now", now).addValue("by", userId, Types.OTHER);
            // The update takes the row lock; it changes nothing when the stock is no longer all there.
            if (jdbc.update("""
                    update stock_balance set qty = qty - :qty, updated_at = :now, updated_by = :by,
                           version = version + 1
                     where tenant_id = :tenantId and batch_id = :batch and qty >= :qty""", p) != 1) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_STOCK_ALREADY_USED",
                        "Some of this stock has already been sold or moved, so the invoice can't be reversed. "
                                + "Use a purchase return instead.");
            }
            movement(p);
        }
    }

    private void movement(MapSqlParameterSource p) {
        jdbc.update("""
                insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, movement_type,
                       source_type, source_id, source_line_id, occurred_at, created_at, created_by)
                values (:movement, :tenantId, :branchId, :batch, :change, 'PURCHASE', 'PURCHASE_INVOICE', :invoice,
                        :line, :now, :now, :by)""", p);
    }
}
