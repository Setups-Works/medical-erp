package com.setupsworks.marunthagam.modules.subscription.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.subscription.domain.LicenseKeyCodec;
import com.setupsworks.marunthagam.modules.subscription.domain.LicenseKeyHasher;
import com.setupsworks.marunthagam.modules.subscription.domain.LicenseRenewal;
import com.setupsworks.marunthagam.modules.subscription.api.LicenseCertificates;
import com.setupsworks.marunthagam.modules.subscription.repository.LicenseAttemptStore;
import com.setupsworks.marunthagam.modules.subscription.repository.LicenseStore;
import com.setupsworks.marunthagam.modules.subscription.repository.LicenseStore.Licence;
import com.setupsworks.marunthagam.modules.subscription.repository.PlanStore;
import com.setupsworks.marunthagam.modules.subscription.repository.PlanStore.PlanRow;
import com.setupsworks.marunthagam.modules.subscription.repository.SubscriptionStore;
import com.setupsworks.marunthagam.modules.subscription.repository.SubscriptionStore.Row;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import jakarta.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Activating a license key (LIC-03, LICENSING.md sections 3, 5 and 9). The business owner types the key Marunthagam sold them;
 * the server binds it to <em>the business in the token</em> and gives the business that licence's plan.
 *
 * <p>What this protects (see subscription/AGENTS.md):
 * <ul>
 * <li>An unknown, already used, revoked or expired key, and one with a wrong check character, all get the very same
 * answer ({@code SUBSCRIPTION_LICENSE_INVALID}, same words, same status), so keys cannot be probed. The unknown and
 * used paths run the same two statements. The real reason goes only to the attempt log.</li>
 * <li>5 counted attempts in 15 minutes per business (config); the next one is 429 with Retry-After and says nothing
 * about the key. Refused attempts are recorded but do not extend the lock-out.</li>
 * <li>Every attempt is one row in the insert-only {@code license_activation_attempt}, written in the same transaction
 * as its outcome and committed even when the person gets an error (the failure is returned, not thrown, inside the
 * transaction). Only the first 8 hex characters of the keyed hash are kept.</li>
 * <li>The key is hashed once with the secret pepper and then only the hash is used; the key is never logged, audited or
 * put in an error. The audit entry shows its last four characters.</li>
 * <li>Binding is a single {@code UPDATE ... WHERE status = 'ISSUED' AND tenant_id IS NULL}: two simultaneous
 * activations of one key have exactly one winner. Attempts of one business are serialised by an advisory lock.</li>
 * </ul>
 * Runs in the system scope (RLS bypassed) because the {@code license} table is platform data; every statement is
 * keyed by the tenant and user of the verified token, never by anything in the request. A second key on a licensed business is the renewal or upgrade
 * of LIC-10.
 */
@Service
public class LicenseActivationService {

    public static final String ACTIVATE = "subscription.license.activate";
    public static final String VIEW = "subscription.license.view";

    private static final Logger log = LoggerFactory.getLogger(LicenseActivationService.class);

    /** What the business sees. {@code activated} is true once a license key is bound to it. */
    public record LicenseState(boolean activated, String licenseStatus, LicensePlan plan, LocalDate validFrom,
            LocalDate validUntil, String keyLast4, Instant activatedAt, LicenseLimits limits, List<String> features,
            boolean trial, int graceDays, long version, String certificate) {
    }

    public record LicensePlan(String code, String name, String edition) {
    }

    /** Null = no limit. */
    public record LicenseLimits(Integer maxUsers, Integer maxBranches, Integer maxDevices, Integer maxInvoicesPerMonth) {
    }

    /** The answer when a key could not be used: one outcome for every reason. */
    private enum Kind {
        SUCCESS, INVALID, RATE_LIMITED, ALREADY_LICENSED
    }

    private record Result(Kind kind, long retryAfterSeconds) {
        static final Result INVALID = new Result(Kind.INVALID, 0);
        static final Result ALREADY = new Result(Kind.ALREADY_LICENSED, 0);
        static final Result SUCCESS = new Result(Kind.SUCCESS, 0);
    }

    /** Thrown for a 429 so the controller can add the Retry-After header. */
    public static class RateLimited extends MarunthagamException {
        private final long retryAfterSeconds;

        RateLimited(long retryAfterSeconds) {
            super(HttpStatus.TOO_MANY_REQUESTS, "SUBSCRIPTION_LICENSE_RATE_LIMITED",
                    "Too many attempts. Try again in " + minutes(retryAfterSeconds) + ".");
            this.retryAfterSeconds = retryAfterSeconds;
            setProperty("retryAfterSeconds", retryAfterSeconds);
        }

        public long retryAfterSeconds() {
            return retryAfterSeconds;
        }

        private static String minutes(long seconds) {
            long m = Math.max(1, (seconds + 59) / 60);
            return m == 1 ? "1 minute" : m + " minutes";
        }
    }

    private final LicenseStore licenses;
    private final LicenseAttemptStore attempts;
    private final SubscriptionStore subscriptions;
    private final PlanStore plans;
    private final LicenseKeyHasher hasher;
    private final LicenseProperties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final LicenseCertificates certificates;
    private final TransactionTemplate tx;
    private final TransactionTemplate readTx;

    LicenseActivationService(LicenseStore licenses, LicenseAttemptStore attempts, SubscriptionStore subscriptions,
            PlanStore plans, LicenseKeyHasher hasher, LicenseProperties properties, PermissionChecker permissions,
            AuditRecorder audit, Clock clock, PlatformTransactionManager transactionManager,
            LicenseCertificates certificates) {
        this.certificates = certificates;
        this.licenses = licenses;
        this.attempts = attempts;
        this.subscriptions = subscriptions;
        this.plans = plans;
        this.hasher = hasher;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
        this.readTx = new TransactionTemplate(transactionManager);
        this.readTx.setReadOnly(true);
    }

    /** The business's current license and plan (for the page, and Settings → License later). */
    public LicenseState current() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        promoteIfDue(tenantId);
        return readTx.execute(s -> state(tenantId));
    }

    public LicenseState activate(String rawKey) {
        permissions.require(ACTIVATE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (!hasher.configured()) {
            recordOnly(tenantId, userId, "NOT_CONFIGURED");
            throw LicenseKeyHasher.notConfigured();
        }
        Result result;
        try {
            result = TenantContext.callAsSystem(() -> tx.execute(s -> attempt(tenantId, userId, rawKey)));
        } catch (DuplicateKeyException e) {
            // Two different keys for one business at once: the advisory lock prevents it, the unique index is the net.
            recordOnly(tenantId, userId, "TENANT_ALREADY_LICENSED");
            throw alreadyActive();
        } catch (MarunthagamException e) {
            // Thrown inside the transaction (a staff change landed at the same moment): everything rolled back, the
            // attempt is still kept.
            recordOnly(tenantId, userId, "ERROR");
            throw e;
        } catch (RuntimeException e) {
            // Rolled back as a whole (the key stays unused). The fault is still an attempt.
            recordOnly(tenantId, userId, "ERROR");
            throw e;
        }
        switch (result.kind()) {
            case SUCCESS:
                return readTx.execute(s -> state(tenantId));
            case RATE_LIMITED:
                throw new RateLimited(result.retryAfterSeconds());
            case ALREADY_LICENSED:
                throw alreadyActive();
            default:
                throw invalid();
        }
    }

    // ------------------------------------------------------------------ one attempt, one transaction

    private Result attempt(UUID tenantId, UUID userId, String rawKey) {
        licenses.lockTenant(tenantId);
        Instant now = clock.instant();
        Instant since = now.minus(Duration.ofMinutes(properties.windowMinutes()));
        long counted = attempts.countSince(tenantId, since);
        if (counted >= properties.maxAttempts()) {
            // The oldest attempt that has to leave the window before there is room again.
            Instant frees = attempts.countedAt(tenantId, since, counted - properties.maxAttempts()).orElse(now)
                    .plus(Duration.ofMinutes(properties.windowMinutes()));
            record(tenantId, userId, now, "RATE_LIMITED", null, null);
            return new Result(Kind.RATE_LIMITED, Math.max(1, Duration.between(now, frees).toSeconds()));
        }
        LicenseKeyCodec.Parsed parsed = LicenseKeyCodec.parse(rawKey);
        if (!parsed.ok()) {
            record(tenantId, userId, now, "MALFORMED", null, null);
            return Result.INVALID;
        }
        byte[] hash = hasher.hash(parsed.canonical());
        String fingerprint = LicenseKeyHasher.fingerprint(hash);
        // Checked before the key is looked at, so the answer never depends on the key. A suspended license can't be
        // renewed around, and only one renewal may wait at a time (R-38).
        var live = licenses.findLive(tenantId).orElse(null);
        if (live != null && (!properties.renewalEnabled() || !"ACTIVE".equals(live.status())
                || licenses.hasScheduledLicense(tenantId))) {
            record(tenantId, userId, now, "TENANT_ALREADY_LICENSED", fingerprint, null);
            return Result.ALREADY;
        }
        LocalDate today = LocalDate.now(clock);
        Licence l;
        if (live == null) {
            var bound = licenses.bind(hash, tenantId, userId, now, today);
            if (bound.isEmpty()) {
                record(tenantId, userId, now, whyNot(hash, today), fingerprint, null);
                return Result.INVALID;
            }
            l = bound.get();
            apply(tenantId, userId, now, l);
        } else {
            var usable = licenses.usable(hash, today);
            if (usable.isEmpty()) {
                record(tenantId, userId, now, whyNot(hash, today), fingerprint, null);
                return Result.INVALID;
            }
            l = renew(tenantId, userId, now, today, live, hash, usable.get());
        }
        PlanRow plan = plan(l);
        audit.record(AuditEvent.of(AuditAction.ACTIVATE, AuditEntity.LICENSE, l.id(),
                "Activated the license key ending " + l.keyLast4() + " (plan " + plan.code() + ")").after(auditValues(l, plan)));
        record(tenantId, userId, now, "SUCCESS", fingerprint, l.id());
        licenses.event(l.id(), "ACTIVATED", "Activated by the business", null, null, now);
        return Result.SUCCESS;
    }

    /** LIC-10: the new key takes over now, or waits for its start date while the old license runs. */
    private Licence renew(UUID tenantId, UUID userId, Instant now, LocalDate today, LicenseStore.Live live,
            byte[] hash, Licence next) {
        Row current = subscriptions.find(tenantId).orElse(null);
        var term = current == null ? new LicenseRenewal.Term(next.startsAt(), next.expiresAt())
                : LicenseRenewal.term(current.planId().equals(next.planId()), current.endsOn(), next.startsAt(),
                        next.expiresAt(), today);
        boolean later = term.startsOn().isAfter(today);
        BigDecimal credit = null;
        if (!later && properties.proRataCreditEnabled() && current != null && !current.trial()) {
            credit = LicenseRenewal.proRataCredit(plans.find(current.planId()).orElseThrow().listPrice(),
                    current.startsOn(), current.endsOn(), today);
        }
        if (!later) {
            retire(live.id(), userId, now);
        }
        // Someone else took the key just now: roll back so the old license stays.
        Licence l = licenses.take(hash, tenantId, userId, now, later ? "SCHEDULED" : "ACTIVE", term.startsOn(),
                term.endsOn(), credit).orElseThrow(LicenseActivationService::invalid);
        if (!later) {
            apply(tenantId, userId, now, l);
        }
        return l;
    }

    /** Puts a waiting renewal in charge once its start date has come. Safe to call any time. */
    public void promoteIfDue(UUID tenantId) {
        TenantContext.runAsSystem(() -> tx.executeWithoutResult(s -> {
            licenses.lockTenant(tenantId);
            licenses.dueScheduled(tenantId, LocalDate.now(clock)).ifPresent(next -> {
                Instant now = clock.instant();
                licenses.findLive(tenantId).ifPresent(old -> retire(old.id(), null, now));
                licenses.promote(next.id(), now);
                apply(tenantId, null, now, next);
                audit.record(AuditEvent.of(AuditAction.ACTIVATE, AuditEntity.LICENSE, next.id(),
                        "The renewal key ending " + next.keyLast4() + " took over").after(auditValues(next, plan(next))));
            });
        }));
    }

    private void retire(UUID licenseId, UUID userId, Instant now) {
        licenses.retire(licenseId, userId, now);
        licenses.event(licenseId, "REVOKED", "Replaced by a newer license key", "Renewal or upgrade", null, now);
    }

    private void apply(UUID tenantId, UUID userId, Instant now, Licence l) {
        applySubscription(tenantId, userId, now, l, plan(l));
    }

    private PlanRow plan(Licence l) {
        return plans.find(l.planId()).orElseThrow(() -> new IllegalStateException("License plan is missing"));
    }

    /** The reason for the attempt log; never shown to anyone. Unknown and used keys both reach this with one SELECT. */
    private String whyNot(byte[] hash, LocalDate today) {
        var peek = licenses.peek(hash);
        if (peek.isEmpty()) {
            return "UNKNOWN";
        }
        return switch (peek.get().status()) {
            case "REVOKED" -> "REVOKED";
            case "ISSUED" -> peek.get().expiresAt().isBefore(today) ? "EXPIRED" : "ALREADY_USED";
            default -> "ALREADY_USED";
        };
    }

    /** The plan snapshot of the business becomes this licence's (a staff-set or trial plan is replaced). */
    private void applySubscription(UUID tenantId, UUID userId, Instant now, Licence l, PlanRow plan) {
        Row existing = subscriptions.find(tenantId).orElse(null);
        Row next = new Row(existing == null ? Uuids.v7() : existing.id(), tenantId, plan.id(), plan.code(),
                plan.name(), l.edition(), l.maxUsers(), l.maxBranches(), l.maxDevices(), l.maxInvoicesPerMonth(),
                l.features(), l.graceDays(), l.trial(), l.startsAt(), l.expiresAt(),
                existing == null ? -1 : existing.version());
        if (existing == null) {
            subscriptions.insert(next, userId, now);
        } else if (!subscriptions.update(next, userId, now)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Try again.");
        }
    }

    private static Map<String, Object> auditValues(Licence l, PlanRow plan) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("keyLast4", l.keyLast4());
        values.put("plan", plan.code());
        values.put("edition", l.edition());
        values.put("validFrom", l.startsAt().toString());
        values.put("validUntil", l.expiresAt().toString());
        return values;
    }

    private void record(UUID tenantId, UUID userId, Instant at, String outcome, String fingerprint, UUID licenseId) {
        attempts.insert(Uuids.v7(), tenantId, userId, at, outcome, fingerprint, licenseId, sourceIp());
    }

    /** An attempt that has no transaction of its own to ride on (a fault, a missing pepper). Never hides the error. */
    private void recordOnly(UUID tenantId, UUID userId, String outcome) {
        try {
            TenantContext.runAsSystem(() -> tx.executeWithoutResult(s -> record(tenantId, userId, clock.instant(), outcome, null, null)));
        } catch (RuntimeException e) {
            log.warn("Couldn't record a license activation attempt ({})", outcome);
        }
    }

    // ------------------------------------------------------------------ view

    private LicenseState state(UUID tenantId) {
        var live = licenses.findLive(tenantId).orElse(null);
        var sub = subscriptions.find(tenantId).orElse(null);
        if (sub == null) {
            return new LicenseState(live != null, live == null ? null : live.status(), null, null, null,
                    live == null ? null : live.keyLast4(), live == null ? null : live.activatedAt(),
                    new LicenseLimits(null, null, null, null), List.of(), false, 0, 0, null);
        }
        return new LicenseState(live != null, live == null ? null : live.status(),
                new LicensePlan(sub.planCode(), sub.planName(), sub.edition()), sub.startsOn(), sub.endsOn(),
                live == null ? null : live.keyLast4(), live == null ? null : live.activatedAt(),
                new LicenseLimits(sub.maxUsers(), sub.maxBranches(), sub.maxDevices(), sub.maxInvoicesPerMonth()),
                sub.features(), sub.trial(), sub.graceDays(), sub.version(),
                certificates.forTenant(tenantId).orElse(null));
    }

    // ------------------------------------------------------------------ errors (one text per reason class)

    /** The one answer for every key problem. Keep it identical for unknown, used, revoked, expired and mistyped keys. */
    static MarunthagamException invalid() {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SUBSCRIPTION_LICENSE_INVALID",
                "This license key could not be activated. Check it and try again, or contact support.");
    }

    private static MarunthagamException alreadyActive() {
        return new MarunthagamException(HttpStatus.CONFLICT, "SUBSCRIPTION_LICENSE_ALREADY_ACTIVE",
                "This business already has an active license. To renew or change it, contact Marunthagam support.");
    }

    private static String sourceIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest request = attrs.getRequest();
            String addr = request.getRemoteAddr();
            return addr == null ? null : addr.length() <= 45 ? addr : addr.substring(0, 45);
        }
        return null;
    }
}
