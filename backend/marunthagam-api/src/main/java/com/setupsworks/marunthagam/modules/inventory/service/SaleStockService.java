package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock;
import com.setupsworks.marunthagam.modules.inventory.api.SaleStock;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The sale side of the stock ledger. The invoice that calls this is the audited record. */
@Service
class SaleStockService implements SaleStock {

    /** A loose sale rounds each part of a pack to 4 decimals; a shortfall this small is that rounding, not stock. */
    private static final BigDecimal ROUNDING_SLACK = new BigDecimal("0.001");

    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;
    private final ProhibitedStock prohibited;
    private final SaleBatchGuard guard;

    SaleStockService(NamedParameterJdbcTemplate jdbc, Clock clock, ProhibitedStock prohibited, SaleBatchGuard guard) {
        this.jdbc = jdbc;
        this.prohibited = prohibited;
        this.guard = guard;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Batch> sellable(UUID tenantId, UUID branchId, Collection<UUID> itemIds, LocalDate lastBlockedDate) {
        if (itemIds.isEmpty()) {
            return List.of();
        }
        return allowed(tenantId, jdbc.query("""
                select b.id, b.item_id, b.batch_no, b.expiry_date, b.mrp, b.selling_rate, s.qty,
                       coalesce(b.landed_cost, b.purchase_rate) as unit_cost
                  from batch b join stock_balance s on s.batch_id = b.id and s.tenant_id = b.tenant_id
                 where b.tenant_id = :tenantId and b.branch_id = :branchId and b.item_id in (:items)
                   and b.status = 'ACTIVE' and s.qty > 0 and b.expiry_date > :blocked
                 order by b.expiry_date, b.batch_no, b.id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId)
                        .addValue("items", itemIds).addValue("blocked", lastBlockedDate),
                (rs, n) -> new Batch(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class),
                        rs.getString("batch_no"), rs.getObject("expiry_date", LocalDate.class),
                        rs.getBigDecimal("mrp"), rs.getBigDecimal("selling_rate"), rs.getBigDecimal("qty"),
                        rs.getBigDecimal("unit_cost"))));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Batch> allSellable(UUID tenantId, UUID branchId, LocalDate lastBlockedDate, int limit) {
        return allowed(tenantId, jdbc.query("""
                select b.id, b.item_id, b.batch_no, b.expiry_date, b.mrp, b.selling_rate, s.qty,
                       coalesce(b.landed_cost, b.purchase_rate) as unit_cost
                  from batch b join stock_balance s on s.batch_id = b.id and s.tenant_id = b.tenant_id
                 where b.tenant_id = :tenantId and b.branch_id = :branchId
                   and b.status = 'ACTIVE' and s.qty > 0 and b.expiry_date > :blocked
                 order by b.item_id, b.expiry_date, b.batch_no, b.id
                 limit :limit""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId)
                        .addValue("blocked", lastBlockedDate).addValue("limit", limit),
                (rs, n) -> new Batch(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class),
                        rs.getString("batch_no"), rs.getObject("expiry_date", LocalDate.class),
                        rs.getBigDecimal("mrp"), rs.getBigDecimal("selling_rate"), rs.getBigDecimal("qty"),
                        rs.getBigDecimal("unit_cost"))));
    }

    private List<Batch> allowed(UUID tenantId, List<Batch> batches) {
        List<ProhibitedStock.Entry> listed = prohibited.active(tenantId, batches.stream().map(Batch::itemId).distinct().toList());
        return listed.isEmpty() ? batches : batches.stream()
                .filter(b -> ProhibitedStock.covering(listed, b.itemId(), b.batchNo()).isEmpty()).toList();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void sell(UUID tenantId, UUID branchId, UUID invoiceId, List<Take> takes, UUID userId) {
        Timestamp now = Timestamp.from(clock.instant());
        guard.check(tenantId, branchId, takes.stream().map(Take::batchId).distinct().toList(), false);
        // Batch order, so two counters selling the same batches can't deadlock.
        List<Take> ordered = new ArrayList<>(takes);
        ordered.sort(Comparator.comparing(Take::batchId));
        for (Take t : ordered) {
            MapSqlParameterSource p = new MapSqlParameterSource("tenantId", tenantId).addValue("batch", t.batchId())
                    .addValue("branchId", branchId).addValue("line", t.lineId()).addValue("invoice", invoiceId)
                    .addValue("movement", Uuids.v7()).addValue("qty", t.qty()).addValue("slack", ROUNDING_SLACK)
                    .addValue("reason", t.reason(), Types.VARCHAR)
                    .addValue("now", now).addValue("by", userId, Types.OTHER);
            List<BigDecimal> taken = jdbc.query("""
                    with held as (
                        select batch_id, qty from stock_balance
                         where tenant_id = :tenantId and branch_id = :branchId and batch_id = :batch for update
                    )
                    update stock_balance s set qty = s.qty - least(s.qty, :qty), updated_at = :now,
                           updated_by = :by, version = s.version + 1
                      from held
                     where s.batch_id = held.batch_id and s.tenant_id = :tenantId and held.qty + :slack >= :qty
                    returning least(held.qty, :qty)""", p, (rs, n) -> rs.getBigDecimal(1));
            if (taken.isEmpty() || taken.get(0).signum() <= 0) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_STOCK_SHORT",
                        "This batch doesn't have that much left. Pick the batch again.")
                        .setProperty("batchId", t.batchId().toString());
            }
            p.addValue("change", taken.get(0).negate());
            jdbc.update("""
                    insert into inventory_movement (id, tenant_id, branch_id, batch_id, qty_change, movement_type,
                           source_type, source_id, source_line_id, reason, occurred_at, created_at, created_by)
                    values (:movement, :tenantId, :branchId, :batch, :change, 'SALE', 'SALES_INVOICE', :invoice,
                            :line, :reason, :now, :now, :by)""", p);
        }
    }
}
