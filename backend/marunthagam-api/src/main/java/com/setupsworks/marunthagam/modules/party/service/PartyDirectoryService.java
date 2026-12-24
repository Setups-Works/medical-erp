package com.setupsworks.marunthagam.modules.party.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.PartyDirectory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class PartyDirectoryService implements PartyDirectory {

    private final NamedParameterJdbcTemplate jdbc;

    PartyDirectoryService(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PartyName> all(UUID tenantId) {
        return jdbc.query("""
                select id, party_type, code, name from party
                 where tenant_id = :tenantId and merged_into_id is null and party_type in ('SUPPLIER', 'CUSTOMER', 'RETAILER')
                 order by id""", new MapSqlParameterSource("tenantId", tenantId),
                (rs, n) -> new PartyName(rs.getObject("id", UUID.class), "SUPPLIER".equals(rs.getString("party_type")),
                        rs.getString("code"), rs.getString("name")));
    }
}
