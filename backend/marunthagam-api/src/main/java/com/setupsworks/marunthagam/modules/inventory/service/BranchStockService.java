package com.setupsworks.marunthagam.modules.inventory.service;

import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.api.BranchStock;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link BranchStock} over the stock ledger, under the RLS tenant. The cost rule is that of {@link StockRules}. */
@Service
class BranchStockService implements BranchStock {

    private static final String VALUE = "round(s.qty * coalesce(b.landed_cost, b.purchase_rate, 0), 4)";
    private static final String EXPIRED = "b.expiry_date < :today";
    private static final String NEAR = "b.expiry_date >= :today and b.expiry_date <= :nearLimit";

    private final NamedParameterJdbcTemplate jdbc;
    private final InventoryProperties properties;
    private final Clock clock;

    BranchStockService(NamedParameterJdbcTemplate jdbc, InventoryProperties properties, Clock clock) {
        this.jdbc = jdbc;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public int nearExpiryDays() {
        return properties.nearExpiryDays();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, Figures> byBranch(UUID tenantId) {
        LocalDate today = StockRules.today(clock);
        Map<UUID, Figures> out = new HashMap<>();
        jdbc.query("select s.branch_id, coalesce(sum(" + VALUE + "), 0) as stock_value, "
                + "count(*) filter (where " + EXPIRED + ") as expired, "
                + "coalesce(sum(" + VALUE + ") filter (where " + EXPIRED + "), 0) as expired_value, "
                + "count(*) filter (where " + NEAR + ") as near, "
                + "coalesce(sum(" + VALUE + ") filter (where " + NEAR + "), 0) as near_value "
                + "from stock_balance s join batch b on b.tenant_id = s.tenant_id and b.id = s.batch_id "
                + "where s.tenant_id = :tenantId and s.qty > 0 group by s.branch_id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("today", Date.valueOf(today)).addValue(
                        "nearLimit", Date.valueOf(StockRules.nearExpiryLimit(today, properties.nearExpiryDays()))),
                rs -> {
                    out.put(rs.getObject("branch_id", UUID.class),
                            new Figures(rs.getBigDecimal("stock_value"), rs.getLong("expired"),
                                    rs.getBigDecimal("expired_value"), rs.getLong("near"),
                                    rs.getBigDecimal("near_value")));
                });
        return out;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, SaleCost> saleCosts(UUID tenantId, Collection<UUID> invoiceIds) {
        Map<UUID, SaleCost> out = new HashMap<>();
        if (invoiceIds.isEmpty()) {
            return out;
        }
        jdbc.query("""
                select invoice_id, coalesce(sum(cost), 0) as cost, count(*) filter (where costed) as costed_lines
                  from (select m.source_id as invoice_id, m.source_line_id,
                               round(sum(-m.qty_change * coalesce(b.landed_cost, b.purchase_rate, 0)), 4) as cost,
                               bool_and(coalesce(b.landed_cost, b.purchase_rate) is not null) as costed
                          from inventory_movement m
                          join batch b on b.tenant_id = m.tenant_id and b.id = m.batch_id
                         where m.tenant_id = :tenantId and m.movement_type = 'SALE' and m.source_type = 'SALES_INVOICE'
                           and m.source_id in (:ids)
                         group by m.source_id, m.source_line_id) per_line
                 group by invoice_id
                """, new MapSqlParameterSource("tenantId", tenantId).addValue("ids", invoiceIds), rs -> {
                    out.put(rs.getObject("invoice_id", UUID.class),
                            new SaleCost(rs.getBigDecimal("cost"), rs.getInt("costed_lines")));
                });
        return out;
    }
}
