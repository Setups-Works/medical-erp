package com.setupsworks.marunthagam.modules.catalog.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.setupsworks.marunthagam.modules.tenancy.api.DataHealthCheck;

/** Medicines without an HSN code (ADM-14). Read only. */
@Component
class MissingHsnHealthCheck implements DataHealthCheck {

    private final NamedParameterJdbcTemplate jdbc;

    MissingHsnHealthCheck(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String code() {
        return "ITEM_WITHOUT_HSN";
    }

    @Override
    public String title() {
        return "Medicines without an HSN code";
    }

    @Override
    public int order() {
        return 30;
    }

    @Override
    public Found run(UUID tenantId, int limit) {
        List<Finding> rows = new ArrayList<>();
        long[] total = { 0 };
        jdbc.query("""
                select id, name, count(*) over () as total
                  from item
                 where tenant_id = :tenantId and is_active and merged_into_id is null
                   and (hsn_code is null or btrim(hsn_code) = '')
                 order by name, id
                 limit :limit
""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("limit", limit), rs -> {
                    total[0] = rs.getLong("total");
                    rows.add(new Finding(rs.getString("name"), "No HSN code", "/masters/items/edit/?id=" + rs.getString("id")));
                });
        return new Found(total[0], rows);
    }
}
