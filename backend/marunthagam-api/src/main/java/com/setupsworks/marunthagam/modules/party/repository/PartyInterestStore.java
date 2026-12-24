package com.setupsworks.marunthagam.modules.party.repository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** The interest columns of {@code party} (PTY-29), under the RLS tenant. */
@Repository
public class PartyInterestStore {

    public record Row(String partyType, long version, BigDecimal interestPct, String interestBasis, boolean merged) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    PartyInterestStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Row> find(UUID tenantId, UUID partyId) {
        return jdbc.query("""
                select party_type, version, interest_pct, interest_basis, merged_into_id is not null as merged
                  from party where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId),
                (rs, n) -> new Row(rs.getString("party_type"), rs.getLong("version"), rs.getBigDecimal("interest_pct"),
                        rs.getString("interest_basis"), rs.getBoolean("merged"))).stream().findFirst();
    }

    /** False when the version moved on. */
    public boolean set(UUID tenantId, UUID partyId, BigDecimal pct, String basis, long version, UUID by, Instant now) {
        return jdbc.update("""
                update party set interest_pct = :pct, interest_basis = :basis, updated_at = :now, updated_by = :by,
                       version = version + 1
                 where tenant_id = :tenantId and id = :id and version = :version""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId).addValue("version", version)
                        .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now))
                        .addValue("pct", pct, Types.NUMERIC).addValue("basis", basis, Types.VARCHAR)) == 1;
    }
}
