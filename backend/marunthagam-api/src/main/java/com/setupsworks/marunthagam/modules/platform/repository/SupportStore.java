package com.setupsworks.marunthagam.modules.platform.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** The two doors into a business's support grant (V202612211730); staff never read the grant table itself. */
@Repository
public class SupportStore {

    public record Grant(UUID id, String scope, Instant grantedAt, Instant expiresAt, String note) {
    }

    private final NamedParameterJdbcTemplate jdbc;

    SupportStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The business's active, unexpired grant for Marunthagam support, if its owner gave one. */
    public Optional<Grant> activeGrant(UUID tenantId) {
        return jdbc.query("select * from platform_support_grant(:t)", new MapSqlParameterSource("t", tenantId),
                (rs, i) -> new Grant(rs.getObject("grant_id", UUID.class), rs.getString("scope"),
                        rs.getTimestamp("granted_at").toInstant(), rs.getTimestamp("expires_at").toInstant(),
                        rs.getString("note")))
                .stream().findFirst();
    }

    /** Opens a session on that grant and records it for the business; empty when there is no active grant. */
    public Optional<Grant> open(UUID tenantId, UUID staffId, String staffName) {
        return jdbc.query("select * from platform_support_open(:t, :s, :n)",
                new MapSqlParameterSource("t", tenantId).addValue("s", staffId, java.sql.Types.OTHER)
                        .addValue("n", staffName),
                (rs, i) -> new Grant(rs.getObject("grant_id", UUID.class), rs.getString("scope"), null,
                        rs.getTimestamp("expires_at").toInstant(), null))
                .stream().findFirst();
    }
}
