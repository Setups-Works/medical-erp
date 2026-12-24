package com.setupsworks.marunthagam.modules.crm.service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** PTY-08: how points are earned and what they are worth. */
@Service
public class LoyaltyProgramService {

    public static final String VIEW = "crm.loyalty.view";
    public static final String MANAGE = "crm.loyalty.manage";

    @Schema(name = "LoyaltyProgram")
    public record View(boolean enabled, String pointsPerHundred, String pointValue, int minRedeemPoints,
            long version) {
    }

    @Schema(name = "LoyaltyProgramRequest")
    public record Update(boolean enabled,
            @NotNull @DecimalMin("0") @DecimalMax("10000") @Schema(type = "string") BigDecimal pointsPerHundred,
            @NotNull @DecimalMin("0") @DecimalMax("10000") @Schema(type = "string") BigDecimal pointValue,
            @Min(0) @Max(1000000) int minRedeemPoints, long version) {
    }

    private final JdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    LoyaltyProgramService(JdbcTemplate jdbc, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public View get() {
        permissions.require(VIEW);
        return read(TenantContext.requireTenantId());
    }

    View read(UUID tenantId) {
        return jdbc.query("select * from loyalty_program where tenant_id = ?",
                (rs, i) -> new View(rs.getBoolean("enabled"),
                        rs.getBigDecimal("points_per_hundred").toPlainString(),
                        rs.getBigDecimal("point_value").toPlainString(), rs.getInt("min_redeem_points"),
                        rs.getLong("version")),
                tenantId).stream().findFirst().orElse(new View(false, "0.00", "0.00", 0, -1));
    }

    @Transactional
    public View update(Update in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID by = TenantContext.userId().orElse(null);
        if (in.enabled() && in.pointsPerHundred().signum() == 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CRM_LOYALTY_NO_RATE",
                    "Enter the points earned per 100 before turning loyalty on.")
                    .setProperty("field", "pointsPerHundred");
        }
        View before = read(tenantId);
        Timestamp now = Timestamp.from(clock.instant());
        int changed = before.version() < 0
                ? jdbc.update("""
                        insert into loyalty_program (tenant_id, enabled, points_per_hundred, point_value,
                            min_redeem_points, created_at, created_by, updated_at, updated_by)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict (tenant_id) do nothing""",
                        tenantId, in.enabled(), in.pointsPerHundred(), in.pointValue(), in.minRedeemPoints(), now, by,
                        now, by)
                : jdbc.update("""
                        update loyalty_program set enabled = ?, points_per_hundred = ?, point_value = ?,
                            min_redeem_points = ?, updated_at = ?, updated_by = ?, version = version + 1
                         where tenant_id = ? and version = ?""",
                        in.enabled(), in.pointsPerHundred(), in.pointValue(), in.minRedeemPoints(), now, by, tenantId,
                        in.version());
        if (changed == 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Try again.");
        }
        View after = read(tenantId);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.LOYALTY_PROGRAM, tenantId,
                "Changed the loyalty rules").before(values(before)).after(values(after)));
        return after;
    }

    private static Map<String, Object> values(View v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", v.enabled());
        m.put("pointsPerHundred", v.pointsPerHundred());
        m.put("pointValue", v.pointValue());
        m.put("minRedeemPoints", v.minRedeemPoints());
        return m;
    }
}
