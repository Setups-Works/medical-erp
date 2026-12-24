package com.setupsworks.marunthagam.modules.inventory.service;

import java.sql.Date;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.api.ReorderFacts;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link ReorderFacts} over {@code stock_balance}, {@code batch} and {@code item_branch_setting}, under RLS. */
@Service
class ReorderFactsService implements ReorderFacts {

    private final NamedParameterJdbcTemplate jdbc;

    ReorderFactsService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, ItemStock> stockAndLevels(UUID tenantId, UUID branchId, LocalDate today) {
        Map<UUID, ItemStock> out = new HashMap<>();
        jdbc.query("""
                select coalesce(oh.item_id, s.item_id) as item_id, coalesce(oh.qty, 0) as on_hand,
                       s.min_qty, s.max_qty, s.reorder_qty
                  from (select b.item_id, sum(sb.qty) as qty
                          from stock_balance sb
                          join batch b on b.tenant_id = sb.tenant_id and b.id = sb.batch_id
                         where sb.tenant_id = :tenantId and sb.branch_id = :branchId and b.expiry_date >= :today
                         group by b.item_id) oh
                  full join (select item_id, min_qty, max_qty, reorder_qty from item_branch_setting
                              where tenant_id = :tenantId and branch_id = :branchId) s on s.item_id = oh.item_id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branchId", branchId)
                        .addValue("today", Date.valueOf(today)),
                rs -> {
                    out.put(rs.getObject("item_id", UUID.class), new ItemStock(rs.getBigDecimal("on_hand"),
                            rs.getBigDecimal("min_qty"), rs.getBigDecimal("max_qty"),
                            rs.getBigDecimal("reorder_qty")));
                });
        return out;
    }
}
