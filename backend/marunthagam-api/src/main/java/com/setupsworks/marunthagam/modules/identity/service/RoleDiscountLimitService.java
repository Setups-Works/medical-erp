package com.setupsworks.marunthagam.modules.identity.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.RoleDiscountLimits;
import com.setupsworks.marunthagam.modules.identity.domain.RoleDefinition;
import com.setupsworks.marunthagam.modules.identity.repository.RoleDefinitionRepository;
import com.setupsworks.marunthagam.modules.identity.repository.RoleDiscountLimitStore;
import com.setupsworks.marunthagam.modules.identity.repository.RoleDiscountLimitStore.Limit;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Discount cap per role (Settings home, PLT-13). A role with no cap set has no role-level cap; the cap that applies
 * at the counter is the smallest of the role's, the item's and the party's (CALCULATIONS.md §8, ⚠ Prakalya to
 * confirm), and anything above it needs approval (PLT-19). This service only stores and reads the role's part; the
 * pricing module enforces it through {@link RoleDiscountLimits}.
 *
 * <p>Reading needs {@code identity.role.view}, changing {@code identity.role.manage}. Only roles the tenant can see
 * (Marunthagam's defaults and its own, not archived) have a cap; any other code is 404. Saving the current value changes
 * nothing: no version, no audit entry.
 */
@Service
public class RoleDiscountLimitService implements RoleDiscountLimits {

    public static final String VIEW = RoleAdminService.VIEW;
    public static final String MANAGE = RoleAdminService.MANAGE;
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final RoleDefinitionRepository roles;
    private final RoleDiscountLimitStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    RoleDiscountLimitService(RoleDefinitionRepository roles, RoleDiscountLimitStore store,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.roles = roles;
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** {@code maxDiscountPct}: decimal text with 2 places ("10.00"), null = no role-level cap. */
    public record RoleDiscountLimit(String roleCode, String roleLabel, String maxDiscountPct, long version) {
    }

    @Transactional(readOnly = true)
    public List<RoleDiscountLimit> list() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Map<String, Limit> limits = store.all(tenantId);
        return roles.findVisible(tenantId).stream().map(r -> view(r, limits.get(r.getCode()))).toList();
    }

    @Transactional
    public RoleDiscountLimit change(String code, BigDecimal pct, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        RoleDefinition role = roles.findVisible(tenantId, code).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "IDENTITY_ROLE_NOT_FOUND", "Role not found."));
        BigDecimal next = normalise(pct);
        Limit current = store.find(tenantId, code).orElse(null);
        long currentVersion = current == null ? 0 : current.version();
        if (currentVersion != version) {
            throw conflict();
        }
        BigDecimal old = current == null ? null : current.maxDiscountPct();
        if (same(old, next)) {
            return view(role, current); // nothing changed: no new version, no audit entry
        }
        if (!store.save(tenantId, code, next, version, TenantContext.userId().orElse(null), clock.instant())) {
            throw conflict();
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ROLE, code, next == null
                ? "Removed the discount limit of " + role.getLabel()
                : "Set the discount limit of " + role.getLabel() + " to " + next.toPlainString() + "%")
                .before(auditValue(old)).after(auditValue(next)));
        return view(role, store.find(tenantId, code).orElseThrow());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BigDecimal> maxDiscountPct(String roleCode) {
        UUID tenantId = TenantContext.requireTenantId();
        return store.find(tenantId, roleCode).map(Limit::maxDiscountPct);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BigDecimal> currentUserMaxDiscountPct() {
        UUID userId = TenantContext.userId()
                .orElseThrow(() -> new IllegalStateException("Discount policy requires an authenticated user."));
        return store.maxForUser(TenantContext.requireTenantId(), userId);
    }

    /** 0 to 100 with at most 2 decimals (the column is numeric(5,2)); anything else is refused, never rounded. */
    static BigDecimal normalise(BigDecimal pct) {
        if (pct == null) {
            return null;
        }
        if (pct.signum() < 0 || pct.compareTo(HUNDRED) > 0 || pct.stripTrailingZeros().scale() > 2) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "IDENTITY_DISCOUNT_LIMIT_INVALID",
                    "Enter a percentage from 0 to 100 with at most 2 decimals.").setProperty("field", "maxDiscountPct");
        }
        return pct.setScale(2, RoundingMode.HALF_UP);
    }

    private static boolean same(BigDecimal a, BigDecimal b) {
        return a == null ? b == null : b != null && a.compareTo(b) == 0;
    }

    private static Map<String, Object> auditValue(BigDecimal v) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("maxDiscountPct", v == null ? null : v.toPlainString());
        return m;
    }

    private static RoleDiscountLimit view(RoleDefinition r, Limit l) {
        BigDecimal pct = l == null ? null : l.maxDiscountPct();
        return new RoleDiscountLimit(r.getCode(), r.getLabel(), pct == null ? null : pct.toPlainString(),
                l == null ? 0 : l.version());
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }
}
