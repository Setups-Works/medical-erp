package com.setupsworks.marunthagam.modules.party.repository;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** The transport-default columns of {@code party} (PTY-26), under the RLS tenant. */
@Repository
public class PartyTransportStore {

    public record Row(String partyType, long version, UUID transporterId, String transportMode, String vehicleType,
            boolean merged) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    PartyTransportStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Row> find(UUID tenantId, UUID partyId) {
        return jdbc.query("""
                select party_type, version, transporter_id, transport_mode, vehicle_type,
                       merged_into_id is not null as merged
                  from party where tenant_id = :tenantId and id = :id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId),
                (rs, n) -> new Row(rs.getString("party_type"), rs.getLong("version"),
                        rs.getObject("transporter_id", UUID.class), rs.getString("transport_mode"),
                        rs.getString("vehicle_type"), rs.getBoolean("merged"))).stream().findFirst();
    }

    /** False when the version moved on. */
    public boolean set(UUID tenantId, UUID partyId, UUID transporterId, String mode, String vehicle, long version,
            UUID by, Instant now) {
        return jdbc.update("""
                update party set transporter_id = :transporter, transport_mode = :mode, vehicle_type = :vehicle,
                       updated_at = :now, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :id and version = :version""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", partyId).addValue("version", version)
                        .addValue("by", by, Types.OTHER).addValue("now", Timestamp.from(now))
                        .addValue("transporter", transporterId, Types.OTHER).addValue("mode", mode, Types.VARCHAR)
                        .addValue("vehicle", vehicle, Types.VARCHAR)) == 1;
    }
}
