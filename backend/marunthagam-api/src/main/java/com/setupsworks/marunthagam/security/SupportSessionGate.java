package com.setupsworks.marunthagam.security;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The door for a support session (PLT-15). On EVERY call it asks the database whether the owner's support access grant
 * is still active (database clock) and, in the same statement, writes the append-only support_access_event row the
 * business reads in Set-up help. No active grant or no event means no call. The function is
 * {@code support_session_record()} (V202612211730).
 */
@Component
public class SupportSessionGate {

    private final JdbcTemplate jdbc;

    SupportSessionGate(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** True when the grant is still active and the call was recorded. */
    boolean admit(UUID tenantId, UUID grantId, UUID staffId, String staffName, String summary) {
        Boolean ok = TenantContext.callAsSystem(() -> jdbc.queryForObject(
                "select support_session_record(?, ?, ?, ?, ?)", Boolean.class, tenantId, grantId, staffId, staffName,
                summary));
        return Boolean.TRUE.equals(ok);
    }
}
