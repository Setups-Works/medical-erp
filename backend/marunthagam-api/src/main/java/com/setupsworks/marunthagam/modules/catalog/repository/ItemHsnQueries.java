package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.HsnUse;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.ItemRef;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** HSN coverage of the active medicines (GST-11 masters check): plain JDBC under the caller's RLS tenant. */
@Repository
public class ItemHsnQueries {

    private final NamedParameterJdbcTemplate jdbc;

    ItemHsnQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<HsnUse> inUse(UUID tenantId) {
        return jdbc.query("""
                select hsn_code, count(*) as n from item
                 where tenant_id = :tenantId and is_active and hsn_code is not null
                 group by hsn_code order by hsn_code""", new MapSqlParameterSource("tenantId", tenantId),
                (rs, n) -> new HsnUse(rs.getString("hsn_code"), rs.getLong("n")));
    }

    public List<ItemRef> withoutHsn(UUID tenantId, int limit) {
        return jdbc.query("""
                select id, name, is_active, discontinued_at is not null as discontinued from item
                 where tenant_id = :tenantId and is_active and hsn_code is null
                 order by lower(name), id limit :limit""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("limit", limit),
                (rs, n) -> new ItemRef(rs.getObject("id", UUID.class), rs.getString("name"), rs.getBoolean("is_active"),
                        rs.getBoolean("discontinued")));
    }

    public long countWithoutHsn(UUID tenantId) {
        Long n = jdbc.queryForObject("select count(*) from item where tenant_id = :tenantId and is_active"
                + " and hsn_code is null", new MapSqlParameterSource("tenantId", tenantId), Long.class);
        return n == null ? 0 : n;
    }
}
