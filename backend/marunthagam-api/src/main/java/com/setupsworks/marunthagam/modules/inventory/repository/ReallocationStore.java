package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** What reallocation reads: stock per branch and medicine, and the sales in the ledger. Read-only; every statement names the tenant. */
@Repository
public class ReallocationStore {

    /** Unexpired, active stock of one medicine at one branch; {@code shortQty} is what expires within the window. */
    public record Stock(UUID branchId, UUID itemId, String itemName, BigDecimal onHand, BigDecimal shortQty, LocalDate earliestExpiry) {
    }

    /** Sales (SALE rows less sales returns) of one medicine at one branch: units in the demand window and the last sale in the non-moving window. */
    public record Sales(UUID branchId, UUID itemId, BigDecimal soldInWindow, Instant lastSale) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ReallocationStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Stock> stock(UUID tenantId, LocalDate today, LocalDate shortUntil) {
        return jdbc.query("""
                select b.branch_id, b.item_id, i.name, sum(s.qty) as on_hand, coalesce(sum(s.qty) filter (where b.expiry_date <= :until), 0) as short_qty,
                       min(b.expiry_date) as earliest
                  from batch b join stock_balance s on s.batch_id = b.id and s.tenant_id = b.tenant_id
                  join item i on i.id = b.item_id and i.tenant_id = b.tenant_id
                 where b.tenant_id = :t and b.status = 'ACTIVE' and b.expiry_date >= :today and s.qty > 0
                 group by b.branch_id, b.item_id, i.name""",
                new MapSqlParameterSource("t", tenantId).addValue("today", Date.valueOf(today)).addValue("until", Date.valueOf(shortUntil)),
                (rs, n) -> new Stock(rs.getObject("branch_id", UUID.class), rs.getObject("item_id", UUID.class), rs.getString("name"), rs.getBigDecimal("on_hand"),
                        rs.getBigDecimal("short_qty"), rs.getDate("earliest").toLocalDate()));
    }

    public List<Sales> sales(UUID tenantId, Instant demandFrom, Instant nonMovingFrom) {
        return jdbc.query("""
                select m.branch_id, b.item_id,
                       coalesce(-sum(m.qty_change) filter (where m.occurred_at >= :demandFrom and m.movement_type in ('SALE', 'SALES_RETURN')), 0) as sold,
                       max(m.occurred_at) filter (where m.movement_type = 'SALE') as last_sale
                  from inventory_movement m join batch b on b.id = m.batch_id and b.tenant_id = m.tenant_id
                 where m.tenant_id = :t and m.movement_type in ('SALE', 'SALES_RETURN') and m.occurred_at >= :from
                 group by m.branch_id, b.item_id""",
                new MapSqlParameterSource("t", tenantId).addValue("demandFrom", Timestamp.from(demandFrom)).addValue("from", Timestamp.from(nonMovingFrom.isBefore(demandFrom) ? nonMovingFrom : demandFrom)),
                (rs, n) -> {
                    Timestamp last = rs.getTimestamp("last_sale");
                    return new Sales(rs.getObject("branch_id", UUID.class), rs.getObject("item_id", UUID.class), rs.getBigDecimal("sold"), last == null ? null : last.toInstant());
                });
    }
}
