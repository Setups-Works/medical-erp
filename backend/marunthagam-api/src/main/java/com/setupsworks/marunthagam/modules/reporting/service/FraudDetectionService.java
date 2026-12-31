package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.notification.api.AlertRecipients;
import com.setupsworks.marunthagam.modules.notification.api.InAppNotifier;
import com.setupsworks.marunthagam.modules.reporting.repository.FraudStore;
import com.setupsworks.marunthagam.modules.reporting.repository.FraudStore.Alert;
import com.setupsworks.marunthagam.modules.reporting.repository.FraudStore.Config;
import com.setupsworks.marunthagam.modules.reporting.repository.FraudStore.Rule;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Insider-fraud detection (/reports/fraud-alerts, SEC-05). Each rule counts (or adds up) what one person did in a window of days ending on the day checked; reaching the rule's threshold raises one alert for that
 * person and day, which the owner works as a case: open, reviewing, then dismissed or confirmed, with a note for every move (notes are never edited). The rules and their starting thresholds are reference data; a
 * business changes, switches off or tightens each in its own rule settings. A daily job checks yesterday for every business; "Run check now" checks today. Alerts are leads, never accusations: the case notes
 * say what was found. Needs reporting.fraud.view to see and .manage to run, work cases and change rules.
 */
@Service
@EnableConfigurationProperties(FraudDetectionService.Properties.class)
public class FraudDetectionService {

    @ConfigurationProperties("meno.reporting.fraud")
    public record Properties(@DefaultValue("25") int pageSize, @DefaultValue("100") int maxPageSize, @DefaultValue("0 30 1 * * *") String cron) {

        public Properties {
            if (pageSize < 1 || maxPageSize < pageSize) {
                throw new IllegalArgumentException("meno.reporting.fraud: page sizes must be positive");
            }
        }
    }

    public static final String VIEW = "reporting.fraud.view";
    public static final String MANAGE = "reporting.fraud.manage";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final Pattern DECIMAL = Pattern.compile("^\\d{1,9}(\\.\\d{1,4})?$");
    private static final Set<String> STATUSES = Set.of("OPEN", "REVIEWING", "DISMISSED", "CONFIRMED");

    @Schema(name = "FraudRule")
    public record RuleView(String code, String label, String description, String unit, boolean enabled, String threshold, int windowDays, boolean usesHours, Integer openHour, Integer closeHour, String defaultThreshold,
            int defaultWindowDays, boolean saved, Long version) {
    }

    @Schema(name = "FraudRuleRequest")
    public record RuleRequest(Boolean enabled, String threshold, Integer windowDays, Integer openHour, Integer closeHour) {
    }

    @Schema(name = "FraudAlert")
    public record AlertView(String id, String rule, String ruleLabel, String userName, LocalDate day, String value, String threshold, String unit, int windowDays, String detail, String status, Instant decidedAt, String decidedBy,
            Instant createdAt, long notes, long version, boolean canWork) {
    }

    @Schema(name = "FraudAlertPage")
    public record AlertPage(List<AlertView> items, int page, int size, long totalItems, int totalPages, long openCount) {
    }

    @Schema(name = "FraudCaseNote")
    public record NoteView(String id, String note, String kind, Instant at, String by) {
    }

    @Schema(name = "FraudAlertDetail")
    public record Detail(AlertView alert, List<NoteView> notes) {
    }

    @Schema(name = "FraudNoteRequest")
    public record NoteRequest(String note) {
    }

    @Schema(name = "FraudStatusRequest")
    public record StatusRequest(String status, String note) {
    }

    @Schema(name = "FraudRunResult")
    public record RunResult(LocalDate day, int rulesChecked, int raised) {
    }

    private final FraudStore store;
    private final Properties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final AlertRecipients recipients;
    private final InAppNotifier notifier;
    private final Clock clock;
    private final TransactionTemplate tx;

    FraudDetectionService(FraudStore store, Properties properties, PermissionChecker permissions, AuditRecorder audit, AlertRecipients recipients, InAppNotifier notifier, Clock clock, PlatformTransactionManager transactionManager) {
        this.store = store;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.recipients = recipients;
        this.notifier = notifier;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    // ---------------------------------------------------------------- rules

    public List<RuleView> rules() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Map<String, Config> mine = new java.util.HashMap<>();
        store.configs(tenantId).forEach(c -> mine.put(c.ruleCode(), c));
        return store.rules().stream().map(r -> view(r, mine.get(r.code()))).toList();
    }

    public RuleView saveRule(String code, Long version, RuleRequest r) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Rule rule = store.rules().stream().filter(x -> x.code().equals(code)).findFirst().orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "FRAUD_RULE_NOT_FOUND", "We couldn’t find that rule."));
        boolean enabled = r == null || r.enabled() == null || r.enabled();
        if (r == null || r.threshold() == null || !DECIMAL.matcher(r.threshold().trim()).matches()) {
            throw bad("threshold", rule.unit().equals("AMOUNT") ? "Enter an amount, up to 4 decimals." : "Enter a whole number or a number with up to 4 decimals.");
        }
        BigDecimal threshold = new BigDecimal(r.threshold().trim()).setScale(4, RoundingMode.HALF_UP);
        if (threshold.signum() <= 0 || threshold.compareTo(BigDecimal.valueOf(1_000_000_000)) > 0) {
            throw bad("threshold", "Enter more than 0 and at most 1,000,000,000.");
        }
        int window = r.windowDays() == null ? rule.defaultWindow() : r.windowDays();
        if (window < 1 || window > 90) {
            throw bad("windowDays", "Choose 1 to 90 days.");
        }
        Integer open = null;
        Integer close = null;
        if (rule.usesHours()) {
            open = r.openHour() == null ? rule.defaultOpenHour() : r.openHour();
            close = r.closeHour() == null ? rule.defaultCloseHour() : r.closeHour();
            if (open < 0 || open > 23 || close < 1 || close > 24 || open >= close) {
                throw bad("openHour", "The opening hour (0 to 23) must be before the closing hour (1 to 24).");
            }
        }
        Integer fo = open;
        Integer fc = close;
        UUID by = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        var existing = store.configs(tenantId).stream().filter(c -> c.ruleCode().equals(code)).findFirst();
        boolean ok = Boolean.TRUE.equals(tx.execute(s -> {
            boolean done;
            if (existing.isEmpty()) {
                store.insertConfig(tenantId, code, enabled, threshold, window, fo, fc, by, now);
                done = true;
            } else {
                done = version != null && store.updateConfig(tenantId, code, version, enabled, threshold, window, fo, fc, by, now);
            }
            if (done) {
                audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.FRAUD_RULE, code, "Set the fraud rule " + rule.label() + ": " + (enabled ? "on" : "off") + ", threshold " + threshold.stripTrailingZeros().toPlainString() + " in " + window + " days"));
            }
            return done;
        }));
        if (!ok) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        return rules().stream().filter(x -> x.code().equals(code)).findFirst().orElseThrow();
    }

    // ---------------------------------------------------------------- alerts and cases

    public AlertPage list(String status, String rule, Integer page, Integer size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        if (status != null && !status.isBlank() && !STATUSES.contains(status)) {
            throw bad("status", "Choose a status from the list.");
        }
        int sz = size == null || size < 1 ? properties.pageSize() : Math.min(size, properties.maxPageSize());
        int pg = page == null || page < 0 ? 0 : page;
        Map<String, Rule> rules = new java.util.HashMap<>();
        store.rules().forEach(r -> rules.put(r.code(), r));
        var result = store.alerts(tenantId, status == null || status.isBlank() ? null : status, rule == null || rule.isBlank() ? null : rule, pg * sz, sz);
        return new AlertPage(result.rows().stream().map(a -> view(a, rules.get(a.ruleCode()))).toList(), pg, sz, result.total(), (int) ((result.total() + sz - 1) / sz), store.openCount(tenantId));
    }

    public Detail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Alert a = find(tenantId, id);
        Rule rule = store.rules().stream().filter(r -> r.code().equals(a.ruleCode())).findFirst().orElseThrow();
        return new Detail(view(a, rule), store.notes(tenantId, id).stream().map(n -> new NoteView(n.id().toString(), n.note(), n.kind(), n.at(), n.by())).toList());
    }

    public Detail addNote(UUID id, NoteRequest r) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        find(tenantId, id);
        String note = checkedNote(r == null ? null : r.note());
        tx.executeWithoutResult(s -> {
            store.insertNote(tenantId, id, note, "NOTE", TenantContext.userId().orElseThrow(), clock.instant());
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.FRAUD_ALERT, id, "Added a note to a fraud case"));
        });
        return get(id);
    }

    /** OPEN to REVIEWING, DISMISSED or CONFIRMED; REVIEWING to DISMISSED or CONFIRMED. Every move needs a note. Dismissed and confirmed cases are final. */
    public Detail setStatus(UUID id, long version, StatusRequest r) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Alert a = find(tenantId, id);
        String status = r == null || r.status() == null ? "" : r.status();
        if (!Set.of("REVIEWING", "DISMISSED", "CONFIRMED").contains(status)) {
            throw bad("status", "Choose Reviewing, Dismissed or Confirmed.");
        }
        String note = checkedNote(r.note());
        if (a.status().equals("DISMISSED") || a.status().equals("CONFIRMED") || (a.status().equals("REVIEWING") && status.equals("REVIEWING"))) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "FRAUD_CASE_FINAL", "This case is already " + a.status().toLowerCase(java.util.Locale.ROOT) + ".");
        }
        UUID by = TenantContext.userId().orElseThrow();
        Instant now = clock.instant();
        boolean ok = Boolean.TRUE.equals(tx.execute(s -> {
            boolean moved = store.setStatus(tenantId, id, version, a.status().equals("OPEN") ? List.of("OPEN") : List.of("REVIEWING"), status, by, now);
            if (moved) {
                store.insertNote(tenantId, id, status + ": " + note, "STATUS", by, now);
                audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.FRAUD_ALERT, id, "Fraud case " + a.ruleCode() + " is now " + status.toLowerCase(java.util.Locale.ROOT)).before(Map.of("status", a.status())).after(Map.of("status", status)));
            }
            return moved;
        }));
        if (!ok) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        return get(id);
    }

    // ---------------------------------------------------------------- checking

    /** Checks today for the signed-in person's business. */
    public RunResult runNow() {
        permissions.require(MANAGE);
        return evaluate(TenantContext.requireTenantId(), LocalDate.now(clock.withZone(INDIA)));
    }

    /** Checks one day for one business (the daily job, and Run now); raises one alert per rule, person and day, and tells the owners once. */
    public RunResult evaluate(UUID tenantId, LocalDate day) {
        Instant to = day.plusDays(1).atStartOfDay(INDIA).toInstant();
        Map<String, Config> mine = new java.util.HashMap<>();
        store.configs(tenantId).forEach(c -> mine.put(c.ruleCode(), c));
        int checked = 0;
        int raised = 0;
        for (Rule r : store.rules()) {
            Config c = mine.get(r.code());
            boolean enabled = c == null || c.enabled();
            if (!enabled) {
                continue;
            }
            checked++;
            BigDecimal threshold = c == null ? r.defaultThreshold() : c.threshold();
            int window = c == null ? r.defaultWindow() : c.windowDays();
            Integer open = c != null && c.openHour() != null ? c.openHour() : r.defaultOpenHour();
            Integer close = c != null && c.closeHour() != null ? c.closeHour() : r.defaultCloseHour();
            Instant from = day.plusDays(1).minusDays(window).atStartOfDay(INDIA).toInstant();
            for (FraudStore.Hit h : store.signal(r.code(), tenantId, from, to, open, close, r.auditEntities())) {
                if (h.value().compareTo(threshold) >= 0) {
                    String detail = describe(r, h.value(), window, threshold);
                    boolean added = Boolean.TRUE.equals(tx.execute(s -> store.insertAlert(tenantId, UUID.randomUUID(), r.code(), h.userId(), day, h.value(), threshold, window, detail, clock.instant())));
                    if (added) {
                        raised++;
                    }
                }
            }
        }
        if (raised > 0) {
            int n = raised;
            tx.executeWithoutResult(s -> TenantContext.callAs(tenantId, TenantContext.userId().orElse(null), () -> {
                for (UUID owner : recipients.holdersOf(tenantId, VIEW)) {
                    notifier.notify(owner, new InAppNotifier.Notice("FRAUD_ALERT", InAppNotifier.Severity.WARNING, n + (n == 1 ? " new fraud alert" : " new fraud alerts"), "Open the fraud alerts to review them as cases.", "/reports/fraud-alerts"));
                }
                return null;
            }));
        }
        return new RunResult(day, checked, raised);
    }

    // ---------------------------------------------------------------- helpers

    private static String describe(Rule r, BigDecimal value, int window, BigDecimal threshold) {
        String shown = r.unit().equals("AMOUNT") ? value.setScale(2, RoundingMode.HALF_UP).toPlainString() : value.stripTrailingZeros().toPlainString();
        return r.label() + ": " + shown + (r.unit().equals("AMOUNT") ? "" : " times") + " in " + window + " days (alert at " + (r.unit().equals("AMOUNT") ? threshold.setScale(2, RoundingMode.HALF_UP) : threshold.stripTrailingZeros()).toPlainString() + ").";
    }

    private Alert find(UUID tenantId, UUID id) {
        return store.alert(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "FRAUD_ALERT_NOT_FOUND", "We couldn’t find that alert."));
    }

    private static String checkedNote(String text) {
        String note = text == null ? "" : text.trim();
        if (note.length() < 3 || note.length() > 1000) {
            throw bad("note", "Write a note of 3 to 1000 characters: what you found or decided.");
        }
        return note;
    }

    private AlertView view(Alert a, Rule rule) {
        boolean open = a.status().equals("OPEN") || a.status().equals("REVIEWING");
        return new AlertView(a.id().toString(), a.ruleCode(), rule == null ? a.ruleCode() : rule.label(), a.userName() == null ? "Unknown person" : a.userName(), a.day(), a.value().stripTrailingZeros().toPlainString(), a.threshold().stripTrailingZeros().toPlainString(),
                rule == null ? "COUNT" : rule.unit(), a.windowDays(), a.detail(), a.status(), a.decidedAt(), a.decidedBy(), a.createdAt(), a.notes(), a.version(), open && permissions.has(MANAGE));
    }

    private static RuleView view(Rule r, Config c) {
        BigDecimal th = c == null ? r.defaultThreshold() : c.threshold();
        return new RuleView(r.code(), r.label(), r.description(), r.unit(), c == null || c.enabled(), th.stripTrailingZeros().toPlainString(), c == null ? r.defaultWindow() : c.windowDays(), r.usesHours(),
                r.usesHours() ? (c != null && c.openHour() != null ? c.openHour() : r.defaultOpenHour()) : null, r.usesHours() ? (c != null && c.closeHour() != null ? c.closeHour() : r.defaultCloseHour()) : null,
                r.defaultThreshold().stripTrailingZeros().toPlainString(), r.defaultWindow(), c != null, c == null ? null : c.version());
    }

    private static MarunthagamException bad(String field, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "FRAUD_INVALID", message).setProperty("field", field);
    }
}
