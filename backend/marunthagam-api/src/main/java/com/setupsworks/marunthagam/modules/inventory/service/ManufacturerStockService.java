package com.setupsworks.marunthagam.modules.inventory.service;

import java.sql.Date;
import java.sql.Types;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.api.ManufacturerStock;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link ManufacturerStock}: plain JDBC under RLS; every statement names the tenant. */
@Service
@Transactional(readOnly = true)
class ManufacturerStockService implements ManufacturerStock {

    private final NamedParameterJdbcTemplate jdbc;

    ManufacturerStockService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Row> rows(UUID tenantId, UUID branchId, LocalDate today, int nearDays) {
        return jdbc.query("""
                select coalesce(g.id::text, '') as k, coalesce(min(g.name), '') as name,
                       coalesce(sum(s.qty), 0) as qty,
                       coalesce(sum(s.qty * coalesce(b.landed_cost, b.purchase_rate, 0)), 0) as value,
                       coalesce(sum(s.qty) filter (where b.expiry_date < :today), 0) as expired_qty,
                       coalesce(sum(s.qty * coalesce(b.landed_cost, b.purchase_rate, 0)) filter (where b.expiry_date < :today), 0) as expired_value,
                       coalesce(sum(s.qty) filter (where b.expiry_date >= :today and b.expiry_date <= :near), 0) as near_qty,
                       coalesce(sum(s.qty * coalesce(b.landed_cost, b.purchase_rate, 0)) filter (where b.expiry_date >= :today and b.expiry_date <= :near), 0) as near_value,
                       count(*) as batches
                  from stock_balance s
                  join batch b on b.id = s.batch_id and b.tenant_id = s.tenant_id
                  join item m on m.id = b.item_id and m.tenant_id = b.tenant_id
                  left join manufacturer g on g.id = m.manufacturer_id and g.tenant_id = m.tenant_id
                 where s.tenant_id = :t and s.qty > 0 and (cast(:branchId as uuid) is null or s.branch_id = :branchId)
                 group by 1
                 order by 4 desc, 2, 1""",
                new MapSqlParameterSource("t", tenantId).addValue("branchId", branchId, Types.OTHER).addValue("today", Date.valueOf(today), Types.DATE).addValue("near", Date.valueOf(today.plusDays(nearDays)), Types.DATE),
                (rs, n) -> new Row(rs.getString("k"), rs.getString("name"), rs.getBigDecimal("qty"), rs.getBigDecimal("value"), rs.getBigDecimal("expired_qty"), rs.getBigDecimal("expired_value"), rs.getBigDecimal("near_qty"),
                        rs.getBigDecimal("near_value"), rs.getLong("batches")));
    }
}
