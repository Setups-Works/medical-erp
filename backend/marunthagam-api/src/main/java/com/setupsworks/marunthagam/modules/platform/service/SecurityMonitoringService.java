package com.setupsworks.marunthagam.modules.platform.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.platform.domain.LogRedactor;
import com.setupsworks.marunthagam.modules.platform.repository.ReleaseStore;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore.Alert;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore.AuditHit;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore.Hit;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore.Rule;
import com.setupsworks.marunthagam.modules.platform.repository.SecurityStore.Setting;
import com.setupsworks.marunthagam.security.PlatformAccess;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Security monitoring (SEC-07). Signals from the API (failed sign-ins, reused refresh tokens, a token on the wrong
 * realm) are stored redacted in {@code security_event}; {@link #evaluate} counts them, and the audit log, against the
 * detection rules (data, not code) and opens one alert per rule and subject per window. Events older than
 * {@code security_event_keep_days} (never less than the 180-day log requirement, R-24) are purged. Staff see the
 * alerts on /platform/security and acknowledge or resolve them.
 */
@Service
public class SecurityMonitoringService {

    private static final Logger log = LoggerFactory.getLogger(SecurityMonitoringService.class);
    private static final int LIST_LIMIT = 200;

    private final SecurityStore store;
    private final ReleaseStore changes;
    private final PlatformAccess access;
    private final Clock clock;

    SecurityMonitoringService(SecurityStore store, ReleaseStore changes, PlatformAccess access, Clock clock) {
        this.store = store;
        this.changes = changes;
        this.access = access;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- ingest (system context)
    /** Stores one signal, redacted. Its own transaction, so a failed sign-in's row survives and a fault here never breaks it. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String kind, UUID tenantId, UUID userId, String ip, String detail) {
        store.insertEvent(Uuids.v7(), clock.instant(), kind, tenantId, userId,
                ip == null ? null : LogRedactor.redact(ip, 45), LogRedactor.redact(detail, 200));
    }

    // ---------------------------------------------------------------- evaluate (system context, scheduled)
    /** Runs every enabled rule; returns how many alerts it opened. */
    @Transactional
    public int evaluate() {
        Instant now = clock.instant();
        int opened = 0;
        for (Rule rule : store.rules()) {
            if (!rule.enabled()) {
                continue;
            }
            Instant since = now.minus(Duration.ofMinutes(rule.windowMinutes()));
            for (Hit hit : hits(rule, since)) {
                if (store.alertSince(rule.code(), hit.subject(), since)) {
                    continue;
                }
                String detail = describe(rule, hit);
                store.insertAlert(Uuids.v7(), rule.code(), rule.severity(), now, hit.subject(), hit.tenantId(),
                        (int) Math.min(hit.hits(), Integer.MAX_VALUE), detail);
                log.warn("Security alert {} ({}): {}", rule.code(), rule.severity(), detail);
                opened++;
            }
        }
        return opened;
    }

    private List<Hit> hits(Rule rule, Instant since) {
        if (rule.source().equals("EVENT")) {
            return store.eventHits(rule.match(), rule.groupBy(), since, rule.threshold());
        }
        List<AuditHit> rows = store.auditHits(List.of(rule.match().split(",")), since, rule.outsideFrom(), rule.outsideTo());
        Map<String, long[]> sums = new HashMap<>();
        Map<String, UUID> tenants = new HashMap<>();
        for (AuditHit r : rows) {
            String key = switch (rule.groupBy()) {
                case "USER" -> String.valueOf(r.userId());
                case "TENANT" -> String.valueOf(r.tenantId());
                default -> r.lastIp() == null ? null : r.lastIp();
            };
            if (key == null) {
                continue;
            }
            long measure = rule.measure().equals("DISTINCT_IP") ? r.ips() : r.hits();
            sums.computeIfAbsent(key, k -> new long[1])[0] += measure;
            tenants.putIfAbsent(key, r.tenantId());
        }
        return sums.entrySet().stream().filter(e -> e.getValue()[0] >= rule.threshold())
                .map(e -> new Hit(e.getKey(), tenants.get(e.getKey()), e.getValue()[0])).toList();
    }

    private static String describe(Rule rule, Hit hit) {
        String what = rule.measure().equals("DISTINCT_IP") ? hit.hits() + " different networks" : hit.hits() + " events";
        return rule.label() + ": " + what + " from " + rule.groupBy().toLowerCase() + " " + hit.subject()
                + " within " + rule.windowMinutes() + " minutes (limit " + rule.threshold() + ").";
    }

    /** Deletes events past the keep window; true retention floor is enforced when the setting is changed. */
    @Transactional
    public int purge() {
        int keep = store.setting("security_event_keep_days").map(Setting::value).orElse(365);
        return store.purgeEventsBefore(clock.instant().minus(Duration.ofDays(keep)));
    }

    // ---------------------------------------------------------------- staff reads and writes
    @Transactional(readOnly = true)
    public List<Rule> rules() {
        access.require(SecurityAssuranceService.VIEW);
        return store.rules();
    }

    @Transactional
    public Rule updateRule(String code, long version, boolean enabled, int threshold, int windowMinutes) {
        access.require(SecurityAssuranceService.MANAGE);
        UUID staff = access.requireUserId();
        Rule cur = store.rule(code).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "SECURITY_RULE_NOT_FOUND", "That detection rule doesn't exist."));
        if (threshold < 1 || threshold > 100000 || windowMinutes < 1 || windowMinutes > 10080) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SECURITY_RULE_RANGE",
                    "Use a limit from 1 to 100000 and a window from 1 minute to 7 days.");
        }
        if (!store.updateRule(code, version, enabled, threshold, windowMinutes, staff, clock.instant())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this. Reload and try again.");
        }
        changes.logChange(staff, "SECURITY_RULE_UPDATE", code, "Rule " + cur.label() + (enabled ? " on" : " off")
                + ", limit " + threshold + " in " + windowMinutes + " minutes", clock.instant());
        return store.rule(code).orElseThrow();
    }

    @Transactional(readOnly = true)
    public List<Alert> alerts(String status) {
        access.require(SecurityAssuranceService.VIEW);
        return store.alerts(status, LIST_LIMIT);
    }

    @Transactional
    public Alert handleAlert(UUID id, String status) {
        access.require(SecurityAssuranceService.MANAGE);
        UUID staff = access.requireUserId();
        Alert cur = store.alert(id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SECURITY_ALERT_NOT_FOUND",
                "That alert doesn't exist."));
        if (!status.equals("ACKNOWLEDGED") && !status.equals("RESOLVED")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SECURITY_STATUS_INVALID", "Choose acknowledge or resolve.");
        }
        if (!store.handleAlert(id, status, staff, clock.instant())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SECURITY_ALERT_CLOSED",
                    cur.status().equals("RESOLVED") ? "This alert is already resolved." : "This alert is already " + status.toLowerCase() + ".");
        }
        changes.logChange(staff, "SECURITY_ALERT_" + status, id.toString(), cur.ruleLabel() + " alert " + status.toLowerCase(),
                clock.instant());
        return store.alert(id).orElseThrow();
    }
}
