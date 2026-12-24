package com.setupsworks.marunthagam.modules.sync.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** What the device-not-synced alert watches (NTF-05): read only, always under one tenant. */
@Repository
public class DeviceAlertStore {

    private final NamedParameterJdbcTemplate jdbc;

    DeviceAlertStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @param lastSyncAt null when the device never synced */
    public record Silent(UUID deviceId, String name, String branchName, Instant lastSyncAt, Instant registeredAt) {
    }

    /** ACTIVE devices whose last sync (or, never synced, whose registration) is older than {@code cutoff}. */
    public List<Silent> silentSince(UUID tenantId, Instant cutoff) {
        return jdbc.query("""
                select d.id, d.name, br.name as branch_name, d.last_sync_at, d.created_at
                  from device d join branch br on br.tenant_id = d.tenant_id and br.id = d.branch_id
                 where d.tenant_id = :tenantId and d.status = 'ACTIVE'
                   and coalesce(d.last_sync_at, d.created_at) < :cutoff
                 order by coalesce(d.last_sync_at, d.created_at), d.id""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("cutoff", Timestamp.from(cutoff)),
                (rs, n) -> new Silent(rs.getObject("id", UUID.class), rs.getString("name"),
                        rs.getString("branch_name"),
                        rs.getTimestamp("last_sync_at") == null ? null : rs.getTimestamp("last_sync_at").toInstant(),
                        rs.getTimestamp("created_at").toInstant()));
    }

    /** How many ACTIVE devices the business has (the tenant health page, PLT-40). */
    public long activeCount(UUID tenantId) {
        Long n = jdbc.queryForObject("select count(*) from device where tenant_id = :tenantId and status = 'ACTIVE'",
                new MapSqlParameterSource("tenantId", tenantId), Long.class);
        return n == null ? 0 : n;
    }
}
