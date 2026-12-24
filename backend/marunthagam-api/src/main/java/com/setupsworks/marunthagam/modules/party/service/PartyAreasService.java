package com.setupsworks.marunthagam.modules.party.service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.PartyAreas;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PartyAreas} over {@code party_address}, under the RLS tenant. */
@Service
@Transactional(readOnly = true)
class PartyAreasService implements PartyAreas {

    private final NamedParameterJdbcTemplate jdbc;

    PartyAreasService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<UUID, String> cities(UUID tenantId) {
        Map<UUID, String> result = new LinkedHashMap<>();
        // UUIDv7 ids are time-ordered, so the lowest id is the first recorded address.
        jdbc.query("select distinct on (party_id) party_id, btrim(city) as city from party_address "
                + "where tenant_id = :tenantId order by party_id, id",
                new MapSqlParameterSource("tenantId", tenantId), rs -> {
                    result.put(rs.getObject("party_id", UUID.class), rs.getString("city"));
                });
        return result;
    }
}
