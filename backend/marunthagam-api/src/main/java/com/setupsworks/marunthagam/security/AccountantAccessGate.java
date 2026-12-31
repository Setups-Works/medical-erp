package com.setupsworks.marunthagam.security;

import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The door for an external accountant (PLT-27). On EVERY call it asks the database whether the person's access is still open (database clock) and, in the same statement, writes the append-only
 * accountant_view row the owner reads on the Accountant access page: no open access or no record means no call. The function is {@code accountant_access_record()} (V202612241600).
 */
@Component
public class AccountantAccessGate {

    private final JdbcTemplate jdbc;
    private final String role;

    AccountantAccessGate(JdbcTemplate jdbc, @Value("${meno.identity.accountant-access.role:EXTERNAL_ACCOUNTANT}") String role) {
        this.jdbc = jdbc;
        this.role = role;
    }

    /** The role code of an external accountant (the invitation is made with it). */
    public String role() {
        return role;
    }

    /** True when the access is open and the call was recorded. */
    boolean admit(UUID tenantId, UUID userId, String method, String path) {
        String result = TenantContext.callAsSystem(() -> jdbc.queryForObject("select accountant_access_record(?, ?, ?, ?)", String.class, tenantId, userId, method, path));
        return "OK".equals(result);
    }
}
