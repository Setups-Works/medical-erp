package com.setupsworks.marunthagam.modules.party.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.party.api.PartyGstinFacts.PartyGstin;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Active parties with a GSTIN (GST-11 masters check): plain JDBC under the caller's RLS tenant. */
@Repository
public class PartyGstinQueries {

    private final NamedParameterJdbcTemplate jdbc;

    PartyGstinQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<PartyGstin> withGstin(UUID tenantId, int limit) {
        return jdbc.query("""
                select id, party_type, code, name, gstin, state_code from party
                 where tenant_id = :tenantId and is_active and gstin is not null and party_type <> 'DOCTOR'
                 order by lower(name), id limit :limit""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("limit", limit),
                (rs, n) -> new PartyGstin(rs.getObject("id", UUID.class), rs.getString("party_type"),
                        rs.getString("code"), rs.getString("name"), rs.getString("gstin"), rs.getString("state_code")));
    }
}
