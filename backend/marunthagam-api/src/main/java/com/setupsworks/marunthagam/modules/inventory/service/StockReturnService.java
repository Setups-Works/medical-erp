package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.inventory.api.StockReturns;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** {@link StockReturns}: balance and insert-only movement. The return that calls this is the audited record. */
@Service
class StockReturnService implements StockReturns {

    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;

    StockReturnService(NamedParameterJdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void toSupplier(UUID tenantId, UUID branchId, UUID returnId, List<Line> lines, UUID userId) {
        move(tenantId, branchId, returnId, lines, userId, "PURCHASE_RETURN", true);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void fromCustomer(UUID tenantId, UUID branchId, UUID returnId, List<Line> lines, UUID userId) {
        move(tenantId, branchId, returnId, lines, userId, "SALES_RETURN", false);
    }

    private void move(UUID tenantId, UUID branchId, UUID returnId, List<Line> lines, UUID userId, String type,
            boolean out) {
        Timestamp now = Timestamp.from(clock.instant());
        // Batch order, so two documents touching the same batches can't deadlock.
        for (Line line : lines.stream().sorted(Comparator.comparing(Line::batchId)).toList()) {
            BigDecimal change = out ? line.qty().negate() : line.qty();
            MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId)
                    .addValue("batch", line.batchId()).addValue("change", change).addValue("type", type)
                    .addValue("source", returnId).addValue("line", line.lineId()).addValue("movement", Uuids.v7())
                    .addValue("now", now).addValue("by", userId, Types.OTHER);
            int changed = jdbc.update("""
                    update stock_balance set qty = qty + :change, updated_at = :now, updated_by = :by,
                           version = version + 1
                     where tenant_id = :tenantId and branch_id = :branchId and batch_id = :batch
                       and qty + :change >= 0""", p);
            if (changed != 1) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_INSUFFICIENT_STOCK",
                        "Not enough stock is available for this batch.")
                        .setProperty("batchId", line.batchId().toString());
            }
            jdbc.update("""
                    insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, movement_type,
                           source_type, source_id, source_line_id, occurred_at, created_at, created_by)
                    values (:movement, :tenantId, :branchId, :batch, :change, :type, :type, :source, :line, :now,
                            :now, :by)""", p);
        }
    }
}
