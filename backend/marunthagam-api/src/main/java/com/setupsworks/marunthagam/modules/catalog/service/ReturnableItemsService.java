package com.setupsworks.marunthagam.modules.catalog.service;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.api.ReturnableItems;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

/** {@link ReturnableItems} over {@code item} and its storage condition, under the RLS tenant. */
@Service
class ReturnableItemsService implements ReturnableItems {

    private final NamedParameterJdbcTemplate jdbc;

    ReturnableItemsService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Facts> find(UUID tenantId, Collection<UUID> itemIds) {
        if (itemIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query("""
                select i.id, i.schedule, coalesce(i.rx_required, false) as rx, coalesce(s.cold_chain, false) as cold
                  from item i
                  left join storage_condition s on s.id = i.storage_condition_id and s.tenant_id = i.tenant_id
                 where i.tenant_id = :tenantId and i.id in (:ids)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("ids", itemIds),
                (rs, n) -> new Facts(rs.getObject("id", UUID.class), rs.getString("schedule"), rs.getBoolean("rx"),
                        rs.getBoolean("cold")));
    }
}
