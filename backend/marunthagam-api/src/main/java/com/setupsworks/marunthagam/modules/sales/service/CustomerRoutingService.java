package com.setupsworks.marunthagam.modules.sales.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.CustomerRouting;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CustomerRouting} over the customer sales setup, under the RLS tenant. */
@Service
@Transactional(readOnly = true)
class CustomerRoutingService implements CustomerRouting {

    private final NamedParameterJdbcTemplate jdbc;

    CustomerRoutingService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<UUID, Routing> all(UUID tenantId) {
        Map<UUID, Routing> result = new LinkedHashMap<>();
        jdbc.query("""
                select c.party_id, r.name as route, s.name as salesman
                  from customer_sales_setup c
                  left join sales_route r on r.id = c.route_id and r.tenant_id = c.tenant_id
                  left join salesman s on s.id = c.salesman_id and s.tenant_id = c.tenant_id
                 where c.tenant_id = :tenantId
                """, new MapSqlParameterSource("tenantId", tenantId), rs -> {
                    result.put(rs.getObject("party_id", UUID.class),
                            new Routing(rs.getString("route"), rs.getString("salesman")));
                });
        return result;
    }
}
