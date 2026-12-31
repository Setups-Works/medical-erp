package com.setupsworks.marunthagam.modules.notification.service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.notification.api.RecipientRoles;
import com.setupsworks.marunthagam.modules.notification.repository.AlertRuleStore;
import com.setupsworks.marunthagam.modules.notification.repository.AlertRuleStore.RuleType;
import com.setupsworks.marunthagam.modules.notification.repository.NotificationMuteStore;
import com.setupsworks.marunthagam.modules.notification.repository.NotificationMuteStore.Mute;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who gets which in-app alert (ADM-04). Everyone gets everything unless it is switched off: for a role (needs
 * {@code notification.rule.view} to see, {@code .manage} to change) or by the person for themselves (no permission:
 * it is their own inbox). Someone with several roles still gets an alert while any one of their roles does. Changes
 * are audited; asking for the state already in force changes nothing.
 */
@Service
public class NotificationChoiceService {

    private final NotificationMuteStore store;
    private final AlertRuleStore types;
    private final RecipientRoles recipients;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    NotificationChoiceService(NotificationMuteStore store, AlertRuleStore types, RecipientRoles recipients,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.types = types;
        this.recipients = recipients;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** {@code offForMyRoles}: my roles switched it off, so it does not arrive whatever my own choice is. */
    @Schema(name = "MyAlert")
    public record MyAlert(String code, String label, String description, boolean enabled, boolean offForMyRoles) {
    }

    @Schema(name = "MyAlerts")
    public record MyAlerts(List<MyAlert> alerts) {
    }

    @Schema(name = "AlertRole")
    public record AlertRole(String code, String label) {
    }

    @Schema(name = "RoleAlert")
    public record RoleAlert(String code, String label, List<String> offRoles) {
    }

    @Schema(name = "RoleAlerts")
    public record RoleAlerts(List<AlertRole> roles, List<RoleAlert> alerts) {
    }

    @Transactional(readOnly = true)
    public MyAlerts mine() {
        return mine(TenantContext.requireTenantId(), me());
    }

    @Transactional
    public MyAlerts setMine(String code, boolean enabled) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = me();
        change(tenantId, type(code), null, userId, "me", enabled);
        return mine(tenantId, userId);
    }

    @Transactional(readOnly = true)
    public RoleAlerts roleChoices() {
        permissions.require(AlertRuleService.VIEW);
        return roleChoices(TenantContext.requireTenantId());
    }

    @Transactional
    public RoleAlerts setRole(String role, String code, boolean enabled) {
        permissions.require(AlertRuleService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        RecipientRoles.Role found = recipients.roles().stream().filter(r -> r.code().equals(role)).findFirst()
                .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "NOTIFICATION_ROLE_UNKNOWN",
                        "This role doesn't exist."));
        change(tenantId, type(code), found.code(), null, found.label(), enabled);
        return roleChoices(tenantId);
    }

    /** Whether an alert of this kind should reach this person. Kinds that are not alert rules always do. */
    boolean delivers(UUID tenantId, UUID userId, String kind) {
        List<Mute> mutes = store.forPerson(tenantId, userId).stream().filter(m -> m.typeCode().equals(kind)).toList();
        return mutes.stream().noneMatch(m -> userId.equals(m.userId())) && !offForRoles(mutes, userId);
    }

    private boolean offForRoles(List<Mute> mutes, UUID userId) {
        if (mutes.stream().noneMatch(m -> m.role() != null)) {
            return false;
        }
        Set<String> held = recipients.rolesOf(userId);
        return !held.isEmpty() && held.stream().allMatch(r -> mutes.stream().anyMatch(m -> r.equals(m.role())));
    }

    private MyAlerts mine(UUID tenantId, UUID userId) {
        List<Mute> mutes = store.forPerson(tenantId, userId);
        return new MyAlerts(types.types().stream().map(t -> {
            Predicate<Mute> same = m -> m.typeCode().equals(t.code());
            List<Mute> ofType = mutes.stream().filter(same).toList();
            return new MyAlert(t.code(), t.label(), t.description(),
                    ofType.stream().noneMatch(m -> userId.equals(m.userId())), offForRoles(ofType, userId));
        }).toList());
    }

    private RoleAlerts roleChoices(UUID tenantId) {
        List<Mute> mutes = store.forPerson(tenantId, me());
        return new RoleAlerts(recipients.roles().stream().map(r -> new AlertRole(r.code(), r.label())).toList(),
                types.types().stream().map(t -> new RoleAlert(t.code(), t.label(), mutes.stream()
                        .filter(m -> m.role() != null && m.typeCode().equals(t.code())).map(Mute::role).sorted()
                        .toList())).toList());
    }

    private void change(UUID tenantId, RuleType type, String role, UUID userId, String who, boolean enabled) {
        var changed = enabled ? store.delete(tenantId, type.code(), role, userId)
                : store.insert(tenantId, Uuids.v7(), type.code(), role, userId,
                        TenantContext.userId().orElse(null), clock.instant());
        changed.ifPresent(id -> audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ALERT_RULE, id,
                "Turned the " + type.label() + " alert " + (enabled ? "on" : "off") + " for " + who)
                .before(Map.of("enabled", !enabled)).after(Map.of("enabled", enabled))));
    }

    private RuleType type(String code) {
        return types.type(code).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "NOTIFICATION_RULE_UNKNOWN",
                "This alert rule doesn't exist."));
    }

    private static UUID me() {
        return TenantContext.userId().orElseThrow(() -> new MarunthagamException(HttpStatus.UNAUTHORIZED,
                "COMMON_UNAUTHENTICATED", "Please sign in again."));
    }
}
