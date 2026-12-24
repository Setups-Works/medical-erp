package com.setupsworks.marunthagam.modules.inventory.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.setupsworks.marunthagam.modules.tenancy.api.DataHealthCheck;

/** Batches below zero (ADM-14). Read only. */
@Component
class NegativeBatchHealthCheck implements DataHealthCheck {

    private final NamedParameterJdbcTemplate jdbc;

    NegativeBatchHealthCheck(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String code() {
        return "NEGATIVE_BATCH";
    }

    @Override
    public String title() {
        return "Batches below zero";
    }

    @Override
    public int order() {
        return 50;
    }

    @Override
    public Found run(UUID tenantId, int limit) {
        List<Finding> rows = new ArrayList<>();
        long[] total = { 0 };
        jdbc.query("""
                select i.name, b.batch_no, m.qty, count(*) over () as total
                  from (select batch_id, sum(qty_change) as qty from inventory_movement
                         where tenant_id = :tenantId group by batch_id having sum(qty_change) < 0) m
                  join batch b on b.tenant_id = :tenantId and b.id = m.batch_id
                  join item i on i.tenant_id = b.tenant_id and i.id = b.item_id
                 order by i.name, b.batch_no
                 limit :limit
""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("limit", limit), rs -> {
                    total[0] = rs.getLong("total");
                    rows.add(new Finding(rs.getString("name") + " · " + rs.getString("batch_no"),
                            "Ledger quantity " + rs.getBigDecimal("qty").toPlainString(), "/inventory/reconciliation/"));
                });
        return new Found(total[0], rows);
    }
}
