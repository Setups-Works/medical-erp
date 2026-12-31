package com.setupsworks.marunthagam.modules.crm.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** PTY-08 / CRM-08: what the counter may give this customer today. */
@Service
public class CustomerBenefitService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    @Schema(name = "CustomerBenefits")
    public record View(String planName, String discountPercent, boolean freeDelivery, boolean loyaltyEnabled,
            long points, String pointValue, int minRedeemPoints) {
    }

    private record Member(String planName, BigDecimal discount, boolean freeDelivery) {
    }

    private final JdbcTemplate jdbc;
    private final LoyaltyProgramService program;
    private final PermissionChecker permissions;
    private final Clock clock;

    CustomerBenefitService(JdbcTemplate jdbc, LoyaltyProgramService program, PermissionChecker permissions,
            Clock clock) {
        this.jdbc = jdbc;
        this.program = program;
        this.permissions = permissions;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public View benefits(UUID partyId) {
        permissions.require(LoyaltyProgramService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        Member member = jdbc.query("""
                select plan_name, discount_percent, free_delivery from membership
                 where tenant_id = ? and party_id = ? and status = 'ACTIVE' and starts_on <= ? and ends_on >= ?
                 order by discount_percent desc limit 1""",
                (rs, i) -> new Member(rs.getString("plan_name"), rs.getBigDecimal("discount_percent"),
                        rs.getBoolean("free_delivery")),
                tenantId, partyId, today, today).stream().findFirst().orElse(null);
        long points = jdbc.queryForObject(
                "select coalesce(sum(points), 0) from loyalty_entry where tenant_id = ? and party_id = ?", Long.class,
                tenantId, partyId);
        var rules = program.read(tenantId);
        return new View(member == null ? null : member.planName(),
                member == null ? null : member.discount().toPlainString(), member != null && member.freeDelivery(),
                rules.enabled(), points, rules.pointValue(), rules.minRedeemPoints());
    }
}
