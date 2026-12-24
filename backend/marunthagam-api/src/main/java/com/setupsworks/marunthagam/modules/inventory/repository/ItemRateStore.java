package com.setupsworks.marunthagam.modules.inventory.repository;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** The latest batch's MRP and cost of a medicine (PRC-03). Read-only; names the tenant. */
@Repository
public class ItemRateStore {

    public record Row(BigDecimal mrp, BigDecimal cost) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    ItemRateStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Row> latest(UUID tenantId, UUID itemId) {
        return jdbc.query("select mrp, coalesce(landed_cost, purchase_rate) as cost from batch where tenant_id = :t and item_id = :i and status <> 'RECALLED' order by created_at desc, id desc limit 1",
                new MapSqlParameterSource("t", tenantId).addValue("i", itemId), (rs, n) -> new Row(rs.getBigDecimal("mrp"), rs.getBigDecimal("cost"))).stream().findFirst();
    }
}
