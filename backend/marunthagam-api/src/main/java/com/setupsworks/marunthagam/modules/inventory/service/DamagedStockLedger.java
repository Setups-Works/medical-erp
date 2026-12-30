package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Clock;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.inventory.api.DamagedStock;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** {@link DamagedStock}: an insert-only movement and its balance, always together. The document that calls this is the audited record. */
@Service
class DamagedStockLedger implements DamagedStock {

    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;

    DamagedStockLedger(NamedParameterJdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> onHand(UUID tenantId, Collection<UUID> batchIds) {
        Map<UUID, BigDecimal> out = new HashMap<>();
        if (!batchIds.isEmpty()) {
            jdbc.query("select batch_id, qty from damaged_stock_balance where tenant_id = :t and batch_id in (:ids) and qty > 0",
                    new MapSqlParameterSource("t", tenantId).addValue("ids", batchIds), rs -> {
                        out.put(rs.getObject(1, UUID.class), rs.getBigDecimal(2));
                    });
        }
        return out;
    }

    /** An approved adjustment with the damage reason: the goods left the shelf and are now here. */
    @Transactional(propagation = Propagation.MANDATORY)
    void writtenOff(UUID tenantId, UUID branchId, UUID adjustmentId, List<Line> lines, UUID userId) {
        moveAll(tenantId, branchId, "WRITTEN_OFF", adjustmentId, lines, false, userId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void fromCustomer(UUID tenantId, UUID branchId, UUID returnId, List<Line> lines, UUID userId) {
        moveAll(tenantId, branchId, "CUSTOMER_RETURN", returnId, lines, false, userId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void toSupplier(UUID tenantId, UUID branchId, UUID returnId, List<Line> lines, UUID userId) {
        moveAll(tenantId, branchId, "SUPPLIER_RETURN", returnId, lines, true, userId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void destroyed(UUID tenantId, UUID branchId, UUID destructionId, List<Line> lines, UUID userId) {
        moveAll(tenantId, branchId, "DESTROYED", destructionId, lines, true, userId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void destructionCancelled(UUID tenantId, UUID branchId, UUID destructionId, List<Line> lines, UUID userId) {
        moveAll(tenantId, branchId, "DESTROY_CANCELLED", destructionId, lines, false, userId);
    }

    private void moveAll(UUID tenantId, UUID branchId, String kind, UUID sourceId, List<Line> lines, boolean out, UUID userId) {
        // Batch order, so two documents touching the same batches can't deadlock.
        for (Line l : lines.stream().sorted(Comparator.comparing(Line::batchId)).toList()) {
            move(tenantId, branchId, l.batchId(), out ? l.qty().negate() : l.qty(), kind, sourceId, l.lineId(), null, null, userId);
        }
    }

    /** One movement and the balance; returns the movement id. */
    UUID move(UUID tenantId, UUID branchId, UUID batchId, BigDecimal change, String kind, UUID sourceId, UUID lineId, String note, UUID key, UUID userId) {
        UUID id = Uuids.v7();
        MapSqlParameterSource p = new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("branch", branchId).addValue("batch", batchId)
                .addValue("change", change).addValue("kind", kind).addValue("source", sourceId, Types.OTHER).addValue("line", lineId, Types.OTHER)
                .addValue("note", note).addValue("key", key, Types.OTHER).addValue("now", Timestamp.from(clock.instant())).addValue("by", userId, Types.OTHER);
        int changed = change.signum() > 0 ? jdbc.update("""
                insert into damaged_stock_balance as d (batch_id, tenant_id, branch_id, qty, updated_at) values (:batch, :t, :branch, :change, :now)
                on conflict (batch_id) do update set qty = d.qty + excluded.qty, updated_at = excluded.updated_at""", p)
                : jdbc.update("""
                        update damaged_stock_balance set qty = qty + :change, updated_at = :now
                         where tenant_id = :t and branch_id = :branch and batch_id = :batch and qty + :change >= 0""", p);
        if (changed != 1) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_DAMAGED_NOT_ENOUGH", "There isn't that much of this batch in damaged stock.")
                    .setProperty("batchId", batchId.toString());
        }
        jdbc.update("""
                insert into damaged_stock_movement (id, tenant_id, branch_id, batch_id, qty_change, kind, source_id, source_line_id, note, idempotency_key,
                                                    occurred_at, created_by)
                values (:id, :t, :branch, :batch, :change, :kind, :source, :line, :note, :key, :now, :by)""", p);
        return id;
    }
}
