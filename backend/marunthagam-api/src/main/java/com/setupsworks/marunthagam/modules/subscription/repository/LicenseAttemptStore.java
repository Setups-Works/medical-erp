package com.setupsworks.marunthagam.modules.subscription.repository;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** {@code license_activation_attempt}: insert-only (a trigger refuses update, delete and truncate). */
@Repository
public class LicenseAttemptStore {

    /** Attempts that are themselves refusals or faults of ours must not keep a business locked out. */
    private static final String COUNTED = "outcome not in ('RATE_LIMITED', 'NOT_CONFIGURED')";

    private final NamedParameterJdbcTemplate jdbc;

    LicenseAttemptStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(UUID id, UUID tenantId, UUID userId, Instant at, String outcome, String fingerprint,
            UUID licenseId, String sourceIp) {
        jdbc.update("""
                insert into license_activation_attempt (id, tenant_id, user_id, at, outcome, key_fingerprint,
                    license_id, source_ip)
                values (:id, :t, :u, :at, :outcome, :fp, :lic, :ip)""",
                new MapSqlParameterSource("id", id).addValue("t", tenantId).addValue("u", userId, Types.OTHER)
                        .addValue("at", Timestamp.from(at)).addValue("outcome", outcome)
                        .addValue("fp", fingerprint).addValue("lic", licenseId, Types.OTHER)
                        .addValue("ip", sourceIp));
    }

    public long countSince(UUID tenantId, Instant since) {
        Long n = jdbc.queryForObject("select count(*) from license_activation_attempt where tenant_id = :t and at > :s and "
                + COUNTED, new MapSqlParameterSource("t", tenantId).addValue("s", Timestamp.from(since)), Long.class);
        return n == null ? 0 : n;
    }

    /** The counted attempt at {@code index} (0 = oldest) inside the window: when it leaves, there is room again. */
    public Optional<Instant> countedAt(UUID tenantId, Instant since, long index) {
        return jdbc.query("select at from license_activation_attempt where tenant_id = :t and at > :s and " + COUNTED
                + " order by at asc offset :i limit 1",
                new MapSqlParameterSource("t", tenantId).addValue("s", Timestamp.from(since)).addValue("i", index),
                (rs, n) -> rs.getTimestamp("at").toInstant()).stream().findFirst();
    }
}
