package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** What the low-stock and near-expiry alerts watch (NTF-05): read only, always under one tenant. */
@Repository
public class StockAlertStore {

    private final NamedParameterJdbcTemplate jdbc;

    StockAlertStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record LowItem(UUID itemId, String itemName, UUID branchId, String branchName, BigDecimal onHand,
            BigDecimal minQty) {
    }

    public record ExpiringBatch(UUID batchId, UUID itemId, String itemName, UUID branchId, String branchName,
            String batchNo, LocalDate expiryDate, BigDecimal qty) {
    }

    /** Items whose stock in ACTIVE batches is at or under the reorder level of that branch (a level of 0 means none set). */
    public List<LowItem> lowStock(UUID tenantId) {
        return jdbc.query("""
                select s.item_id, m.name as item_name, s.branch_id, br.name as branch_name, s.min_qty,
                       coalesce(sum(sb.qty), 0) as on_hand
                  from item_branch_setting s
                  join item m on m.tenant_id = s.tenant_id and m.id = s.item_id
                  join branch br on br.tenant_id = s.tenant_id and br.id = s.branch_id
                  left join batch b on b.tenant_id = s.tenant_id and b.branch_id = s.branch_id
                       and b.item_id = s.item_id and b.status = 'ACTIVE'
                  left join stock_balance sb on sb.tenant_id = b.tenant_id and sb.batch_id = b.id
                 where s.tenant_id = :tenantId and s.min_qty > 0 and m.is_active
                 group by s.item_id, m.name, s.branch_id, br.name, s.min_qty
                having coalesce(sum(sb.qty), 0) <= s.min_qty
                 order by br.name, m.name, s.item_id""",
                new MapSqlParameterSource("tenantId", tenantId),
                (rs, n) -> new LowItem(rs.getObject("item_id", UUID.class), rs.getString("item_name"),
                        rs.getObject("branch_id", UUID.class), rs.getString("branch_name"),
                        rs.getBigDecimal("on_hand"), rs.getBigDecimal("min_qty")));
    }

    /** ACTIVE batches with stock whose expiry falls between {@code today} and {@code until}, soonest first. */
    public List<ExpiringBatch> expiring(UUID tenantId, LocalDate today, LocalDate until) {
        return jdbc.query("""
                select b.id, b.item_id, m.name as item_name, b.branch_id, br.name as branch_name, b.batch_no,
                       b.expiry_date, sb.qty
                  from batch b
                  join stock_balance sb on sb.tenant_id = b.tenant_id and sb.batch_id = b.id
                  join item m on m.tenant_id = b.tenant_id and m.id = b.item_id
                  join branch br on br.tenant_id = b.tenant_id and br.id = b.branch_id
                 where b.tenant_id = :tenantId and b.status = 'ACTIVE' and sb.qty > 0
                   and b.expiry_date between :today and :until
                 order by b.expiry_date, b.id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("today", Date.valueOf(today))
                        .addValue("until", Date.valueOf(until)),
                (rs, n) -> new ExpiringBatch(rs.getObject("id", UUID.class), rs.getObject("item_id", UUID.class),
                        rs.getString("item_name"), rs.getObject("branch_id", UUID.class),
                        rs.getString("branch_name"), rs.getString("batch_no"),
                        rs.getDate("expiry_date").toLocalDate(), rs.getBigDecimal("qty")));
    }
}
