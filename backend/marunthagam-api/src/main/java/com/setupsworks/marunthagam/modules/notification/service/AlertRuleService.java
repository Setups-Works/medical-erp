package com.setupsworks.marunthagam.modules.notification.service;

import java.time.Clock;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.notification.repository.AlertRuleStore;
import com.setupsworks.marunthagam.modules.notification.repository.AlertRuleStore.Choice;
import com.setupsworks.marunthagam.modules.notification.repository.AlertRuleStore.RuleType;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Alert rules (NTF-05): which alerts a business wants and, where it makes sense, how early. The list of rules is
 * platform data; a business's choices are stored only once it changes something, so a business that never touched a
 * rule uses the defaults. This service holds the choices; the evaluators that raise the alerts come with the data they
 * watch (stock, expiry, credit, licences, devices). Reads need {@code notification.rule.view}, writes
 * {@code notification.rule.manage}.
 */
@Service
public class AlertRuleService {

    public static final String VIEW = "notification.rule.view";
    public static final String MANAGE = "notification.rule.manage";

    private final AlertRuleStore store;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    AlertRuleService(AlertRuleStore store, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** One rule as the page shows it. {@code version} is 0 until the business first saves the rule (the ETag). */
    @Schema(name = "AlertRuleView")
    public record AlertRule(String code, String label, String description, String thresholdUnit, Integer minValue,
            Integer maxValue, Integer defaultThreshold, boolean defaultEnabled, boolean enabled, Integer threshold,
            boolean customised, long version) {
    }

    @Schema(name = "AlertRuleList")
    public record AlertRules(List<AlertRule> rules) {
    }

    @Transactional(readOnly = true)
    public AlertRules list() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Map<String, Choice> chosen = new HashMap<>();
        store.choices(tenantId).forEach(c -> chosen.put(c.typeCode(), c));
        return new AlertRules(store.types().stream().map(t -> view(t, chosen.get(t.code()))).toList());
    }

    /**
     * Saves a rule's choice. {@code version} is the ETag the page was shown (0 when never saved). A rule without a
     * threshold must send none; one with a threshold must send it inside its range. A save equal to what is already in
     * force changes nothing (no version, no audit entry).
     */
    @Transactional
    public AlertRule update(String code, long version, boolean enabled, Integer threshold) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        RuleType type = store.type(code).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "NOTIFICATION_RULE_UNKNOWN", "This alert rule doesn't exist."));
        Integer value = checked(type, threshold);
        Choice current = store.choice(tenantId, code).orElse(null);
        if ((current == null ? 0 : current.version()) != version) {
            throw conflict();
        }
        boolean nowEnabled = current == null ? type.defaultEnabled() : current.enabled();
        Integer nowThreshold = current == null ? type.defaultThreshold() : current.threshold();
        UUID by = TenantContext.userId().orElse(null);
        if (enabled == nowEnabled && java.util.Objects.equals(value, nowThreshold)) {
            return view(type, current);
        }
        if (current == null) {
            try {
                store.insert(tenantId, code, enabled, value, by, clock.instant());
            } catch (DataIntegrityViolationException e) {
                throw conflict(); // two first saves at once: the unique key let only one through
            }
        } else if (!store.update(tenantId, code, version, enabled, value, by, clock.instant())) {
            throw conflict();
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ALERT_RULE, store.choice(tenantId, code)
                .map(Choice::id).orElse(null), "Changed the " + type.label() + " alert rule")
                .before(values(nowEnabled, nowThreshold)).after(values(enabled, value)));
        return view(type, store.choice(tenantId, code).orElse(null));
    }

    private static Map<String, Object> values(boolean enabled, Integer threshold) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", enabled);
        m.put("threshold", threshold);
        return m;
    }

    private static Integer checked(RuleType type, Integer threshold) {
        if (type.thresholdUnit() == null) {
            if (threshold != null) {
                throw invalid("NOTIFICATION_RULE_THRESHOLD_NOT_ALLOWED", "This rule has no number to set.");
            }
            return null;
        }
        if (threshold == null) {
            throw invalid("NOTIFICATION_RULE_THRESHOLD_REQUIRED", "Enter how many "
                    + type.thresholdUnit().toLowerCase() + ".");
        }
        if (threshold < type.minValue() || threshold > type.maxValue()) {
            throw invalid("NOTIFICATION_RULE_THRESHOLD_RANGE", "Enter a number from " + type.minValue() + " to "
                    + type.maxValue() + ".");
        }
        return threshold;
    }

    private static AlertRule view(RuleType t, Choice c) {
        boolean stored = c != null;
        return new AlertRule(t.code(), t.label(), t.description(), t.thresholdUnit(), t.minValue(), t.maxValue(),
                t.defaultThreshold(), t.defaultEnabled(), stored ? c.enabled() : t.defaultEnabled(),
                stored ? c.threshold() : t.defaultThreshold(), stored, stored ? c.version() : 0);
    }

    private static MarunthagamException invalid(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }
}
