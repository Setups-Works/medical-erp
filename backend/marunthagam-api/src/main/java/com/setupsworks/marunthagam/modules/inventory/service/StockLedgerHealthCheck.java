package com.setupsworks.marunthagam.modules.inventory.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.setupsworks.marunthagam.modules.tenancy.api.DataHealthCheck;

/** Stock differs from the ledger (ADM-14). Read only. */
@Component
class StockLedgerHealthCheck implements DataHealthCheck {

    private final NamedParameterJdbcTemplate jdbc;

    StockLedgerHealthCheck(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String code() {
        return "STOCK_LEDGER";
    }

    @Override
    public String title() {
        return "Stock differs from the ledger";
    }

    @Override
    public int order() {
        return 10;
    }

    @Override
    public Found run(UUID tenantId, int limit) {
        List<Finding> rows = new ArrayList<>();
        long[] total = { 0 };
        jdbc.query("""
                select i.name, b.batch_no, coalesce(s.qty, 0) as balance, coalesce(m.qty, 0) as ledger,
                       count(*) over () as total
                  from batch b
                  join item i on i.tenant_id = b.tenant_id and i.id = b.item_id
                  left join stock_balance s on s.tenant_id = b.tenant_id and s.batch_id = b.id
                  left join (select batch_id, sum(qty_change) as qty from inventory_movement
                              where tenant_id = :tenantId group by batch_id) m on m.batch_id = b.id
                 where b.tenant_id = :tenantId and coalesce(s.qty, 0) <> coalesce(m.qty, 0)
                 order by i.name, b.batch_no
                 limit :limit
""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("limit", limit), rs -> {
                    total[0] = rs.getLong("total");
                    rows.add(new Finding(rs.getString("name") + " · " + rs.getString("batch_no"),
                            "Stock " + rs.getBigDecimal("balance").toPlainString() + ", ledger " + rs.getBigDecimal("ledger").toPlainString(),
                            "/inventory/reconciliation/"));
                });
        return new Found(total[0], rows);
    }
}
