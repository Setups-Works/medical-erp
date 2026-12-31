package com.setupsworks.marunthagam.modules.sales.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.api.SalesmanLookup;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link SalesmanLookup} over {@code salesman}: bound parameters, tenant filter plus RLS. */
@Service
class SalesmanLookupService implements SalesmanLookup {

    private final NamedParameterJdbcTemplate jdbc;

    SalesmanLookupService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<SalesmanRef> activeSalesmen(UUID tenantId) {
        return jdbc.query("select id, code, name, is_active from salesman where tenant_id = :tenantId and is_active "
                + "order by lower(name), code", new MapSqlParameterSource("tenantId", tenantId), SalesmanLookupService::ref);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SalesmanRef> salesmen(UUID tenantId) {
        return jdbc.query("select id, code, name, is_active from salesman where tenant_id = :tenantId "
                + "order by lower(name), code", new MapSqlParameterSource("tenantId", tenantId), SalesmanLookupService::ref);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SalesmanRef> find(UUID tenantId, UUID id) {
        return jdbc.query("select id, code, name, is_active from salesman where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id), SalesmanLookupService::ref)
                .stream().findFirst();
    }

    private static SalesmanRef ref(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new SalesmanRef(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getBoolean("is_active"));
    }
}
