package com.setupsworks.meno.modules.inventory.service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.setupsworks.meno.common.persistence.Uuids;
import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.modules.inventory.api.ReturnStock;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Ledger movements and the balance cache for posted returns. */
@Service
class ReturnStockService implements ReturnStock {

    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;

    ReturnStockService(NamedParameterJdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void takeBack(UUID tenantId, UUID branchId, UUID returnId, List<Line> lines, UUID userId) {
        for (Line line : ordered(lines)) {
            MapSqlParameterSource p = params(tenantId, branchId, returnId, line, userId).addValue("change", line.qty());
            int updated = jdbc.update("""
                    update stock_balance set qty = qty + :change, updated_at = :now, updated_by = :by,
                           version = version + 1
                     where tenant_id = :tenantId and branch_id = :branchId and batch_id = :batch""", p);
            if (updated == 0) {
                throw new MenoException(HttpStatus.CONFLICT, "INVENTORY_BATCH_NOT_HELD",
                        "This batch isn't held at this branch.").setProperty("batchId", line.batchId().toString());
            }
            movement(p, "SALES_RETURN", "SALES_RETURN");
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void sendBack(UUID tenantId, UUID branchId, UUID returnId, List<Line> lines, UUID userId) {
        for (Line line : ordered(lines)) {
            MapSqlParameterSource p = params(tenantId, branchId, returnId, line, userId)
                    .addValue("change", line.qty().negate()).addValue("qty", line.qty());
            int updated = jdbc.update("""
                    update stock_balance set qty = qty - :qty, updated_at = :now, updated_by = :by,
                           version = version + 1
                     where tenant_id = :tenantId and branch_id = :branchId and batch_id = :batch and qty >= :qty""", p);
            if (updated == 0) {
                throw new MenoException(HttpStatus.CONFLICT, "INVENTORY_STOCK_SHORT",
                        "A batch on this return no longer has that much stock. Cancel the return and make a new one.")
                        .setProperty("batchId", line.batchId().toString());
            }
            movement(p, "PURCHASE_RETURN", "PURCHASE_RETURN");
        }
    }

    /** Batch order, so two postings touching the same batches can't deadlock. */
    private static List<Line> ordered(List<Line> lines) {
        List<Line> out = new ArrayList<>(lines);
        out.sort(Comparator.comparing(Line::batchId));
        return out;
    }

    private MapSqlParameterSource params(UUID tenantId, UUID branchId, UUID returnId, Line line, UUID userId) {
        BigDecimal qty = line.qty();
        if (qty == null || qty.signum() <= 0) {
            throw new IllegalArgumentException("A return movement needs a quantity above 0");
        }
        return new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId)
                .addValue("batch", line.batchId()).addValue("source", returnId).addValue("line", line.lineId())
                .addValue("movement", Uuids.v7()).addValue("now", Timestamp.from(clock.instant()))
                .addValue("by", userId, Types.OTHER);
    }

    private void movement(MapSqlParameterSource p, String type, String source) {
        p.addValue("type", type).addValue("sourceType", source);
        jdbc.update("""
                insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, movement_type,
                       source_type, source_id, source_line_id, occurred_at, created_at, created_by)
                values (:movement, :tenantId, :branchId, :batch, :change, :type, :sourceType, :source, :line, :now,
                        :now, :by)""", p);
    }
}
