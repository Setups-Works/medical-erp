package com.setupsworks.marunthagam.modules.sales.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.SalesmanDirectory;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SalesmanDirectory}: plain JDBC under RLS; every statement names the tenant. */
@Service
@Transactional(readOnly = true)
class SalesmanDirectoryService implements SalesmanDirectory {

    private final NamedParameterJdbcTemplate jdbc;

    SalesmanDirectoryService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Salesman> all(UUID tenantId) {
        return jdbc.query("""
                select s.id, s.code, s.name, s.is_active, s.commission_percent,
                       (select count(*) from customer_sales_setup c where c.tenant_id = s.tenant_id and c.salesman_id = s.id) as customers
                  from salesman s where s.tenant_id = :t order by lower(s.name), s.id""", new MapSqlParameterSource("t", tenantId),
                (rs, n) -> new Salesman(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBoolean(4), rs.getBigDecimal(5), rs.getLong(6)));
    }
}
