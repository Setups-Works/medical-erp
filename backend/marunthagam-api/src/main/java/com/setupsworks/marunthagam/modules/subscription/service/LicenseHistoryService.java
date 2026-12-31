package com.setupsworks.marunthagam.modules.subscription.service;

import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** Every license that has been bound to the business (LIC-09). The key itself is never stored or shown. */
@Service
public class LicenseHistoryService {

    @Schema(name = "LicenseHistoryEntry")
    public record Entry(String planName, String edition, String keyLast4, String status, LocalDate startsOn,
            LocalDate expiresOn,
            java.math.BigDecimal proRataCredit) {
    }

    private final JdbcTemplate jdbc;
    private final PermissionChecker permissions;

    LicenseHistoryService(JdbcTemplate jdbc, PermissionChecker permissions) {
        this.jdbc = jdbc;
        this.permissions = permissions;
    }

    @Transactional(readOnly = true)
    public List<Entry> history() {
        permissions.require(LicenseActivationService.VIEW);
        return jdbc.query("""
                select p.name, l.edition, l.key_last4, l.status, l.starts_at, l.expires_at, l.prorata_credit
                  from license l join plan p on p.id = l.plan_id
                 where l.tenant_id = ? order by l.starts_at desc""",
                (rs, i) -> new Entry(rs.getString("name"), rs.getString("edition"), rs.getString("key_last4"),
                        rs.getString("status"), rs.getObject("starts_at", LocalDate.class),
                        rs.getObject("expires_at", LocalDate.class), rs.getBigDecimal("prorata_credit")),
                TenantContext.requireTenantId());
    }
}
