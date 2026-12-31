package com.setupsworks.marunthagam.modules.subscription.service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.notification.api.EmailSender;
import com.setupsworks.marunthagam.modules.platform.api.PlatformChangeLog;
import com.setupsworks.marunthagam.modules.platform.api.PrivilegedActions;
import com.setupsworks.marunthagam.modules.subscription.domain.LicenseKeyCodec;
import com.setupsworks.marunthagam.modules.subscription.domain.LicenseKeyHasher;
import com.setupsworks.marunthagam.modules.subscription.repository.LicenseConsoleStore;
import com.setupsworks.marunthagam.modules.subscription.repository.LicenseStore;
import com.setupsworks.marunthagam.modules.subscription.repository.PlanStore;
import com.setupsworks.marunthagam.modules.subscription.repository.PlanStore.PlanRow;
import com.setupsworks.marunthagam.modules.subscription.repository.SubscriptionStore;
import com.setupsworks.marunthagam.security.PlatformAccess;

import io.swagger.v3.oas.annotations.media.Schema;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The staff license console (LIC-02, LIC-08): issue a key (shown once), list, look at, extend, change plan, suspend,
 * resume, revoke, re-issue and transfer. Every change needs a reason, is kept in {@code license_event} and
 * {@code platform_change}, and passes the SEC-06 gate. An activated licence's plan snapshot follows it. Suspending or
 * revoking does not yet restrict what a business may do (restricted mode, LIC-06, is not built).
 */
@Service
public class LicenseConsoleService {

    public static final String VIEW = "platform.license.view";
    public static final String MANAGE = "platform.license.manage";

    private static final Pattern GSTIN = Pattern.compile("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern PHONE = Pattern.compile("^[6-9][0-9]{9}$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final Logger log = LoggerFactory.getLogger(LicenseConsoleService.class);

    private final LicenseConsoleStore console;
    private final LicenseStore licenses;
    private final PlanStore plans;
    private final SubscriptionStore subscriptions;
    private final LicenseKeyHasher hasher;
    private final PlatformAccess access;
    private final PlatformChangeLog changes;
    private final PrivilegedActions privileged;
    private final EmailSender email;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    LicenseConsoleService(LicenseConsoleStore console, LicenseStore licenses, PlanStore plans,
            SubscriptionStore subscriptions, LicenseKeyHasher hasher, PlatformAccess access, PlatformChangeLog changes,
            PrivilegedActions privileged, EmailSender email, Clock clock) {
        this.console = console;
        this.licenses = licenses;
        this.plans = plans;
        this.subscriptions = subscriptions;
        this.hasher = hasher;
        this.access = access;
        this.changes = changes;
        this.privileged = privileged;
        this.email = email;
        this.clock = clock;
    }

    /** Null limits take the plan's; a null end date is the start plus the plan's months. */
    public record Issue(String buyerName, String buyerGstin, String buyerEmail, String buyerPhone, UUID planId,
            LocalDate startsAt, LocalDate expiresAt, boolean trial, Integer maxUsers, Integer maxBranches,
            Integer maxDevices, Integer maxInvoicesPerMonth, String notes) {
    }

    @Schema(name = "SoldLicense")
    public record Licence(UUID id, String keyLast4, UUID planId, String planCode, String planName, String buyerName,
            String buyerGstin, String buyerEmail, String buyerPhone, String edition, Integer maxUsers,
            Integer maxBranches, Integer maxDevices, Integer maxInvoicesPerMonth, List<String> features,
            int graceDays, boolean trial, LocalDate startsAt, LocalDate expiresAt, String status, UUID tenantId,
            String tenantName, Instant activatedAt, String notes, Instant createdAt, long version) {
    }

    /** {@code key} is the full key, present only in the answer that created it; it is never stored. */
    @Schema(name = "IssuedLicense")
    public record Issued(Licence licence, String key, boolean emailed) {
    }

    @Schema(name = "SoldLicensePage")
    public record LicencePage(List<Licence> items, int page, int size, long totalItems, int totalPages,
            List<SubscriptionAdminService.PlanOption> planOptions) {
    }

    @Schema(name = "SoldLicenseDetail")
    public record Detail(Licence licence, List<LicenseConsoleStore.Event> events,
            List<LicenseConsoleStore.Attempt> activations) {
    }

    @Transactional(readOnly = true)
    public LicencePage list(String status, UUID planId, LocalDate expiringBefore, String q, int page, int size) {
        access.require(VIEW);
        var filter = new LicenseConsoleStore.Filter(status, planId, expiringBefore, q);
        long total = console.count(filter);
        List<Licence> items = console.page(filter, (long) page * size, size).stream().map(LicenseConsoleService::view)
                .toList();
        LocalDate today = LocalDate.now(clock);
        var options = plans.all().stream().filter(p -> onSale(p, today))
                .map(p -> new SubscriptionAdminService.PlanOption(p.id(), p.code(), p.name(), p.edition())).toList();
        return new LicencePage(items, page, size, total, (int) ((total + size - 1) / size), options);
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) {
        access.require(VIEW);
        return detail(require(id));
    }

    @Transactional
    public Issued issue(Issue in, UUID idempotencyKey) {
        access.require(MANAGE);
        var replay = console.byIdempotencyKey(idempotencyKey);
        if (replay.isPresent()) {
            return new Issued(view(require(replay.get())), null, false);
        }
        String name = text("buyerName", in.buyerName(), 1, 200, "Enter the buyer's name.");
        String gstin = optional("buyerGstin", in.buyerGstin() == null ? null : in.buyerGstin().toUpperCase(java.util.Locale.ROOT),
                GSTIN, "Enter a 15-character GSTIN, or leave it empty.");
        String mail = optional("buyerEmail", in.buyerEmail(), EMAIL, "Enter a valid email address.");
        String phone = optional("buyerPhone", in.buyerPhone(), PHONE, "Enter a 10-digit mobile number.");
        String notes = in.notes() == null || in.notes().isBlank() ? null : text("notes", in.notes(), 1, 500,
                "Notes can be up to 500 characters.");
        if (mail == null) {
            throw at("buyerEmail", bad("SUBSCRIPTION_LICENSE_BUYER_INVALID", "Enter the buyer's email address."));
        }
        PlanRow plan = plan(in.planId());
        LocalDate starts = in.startsAt() == null ? LocalDate.now(clock) : in.startsAt();
        if (in.trial() && in.expiresAt() == null) {
            throw at("expiresAt", bad("SUBSCRIPTION_DATES_INVALID", "Enter the date the trial ends."));
        }
        LocalDate ends = in.expiresAt() == null ? starts.plusMonths(plan.durationMonths()) : in.expiresAt();
        if (ends.isBefore(starts) || ends.isBefore(LocalDate.now(clock))) {
            throw at("expiresAt", bad("SUBSCRIPTION_DATES_INVALID", "The end date can't be before the start date or today."));
        }
        String key = LicenseKeyCodec.generate(random);
        var parsed = LicenseKeyCodec.parse(key);
        UUID id = Uuids.v7();
        Instant now = clock.instant();
        UUID staff = access.requireUserId();
        licenses.insert(new LicenseStore.NewLicense(id, hasher.hash(parsed.canonical()),
                LicenseKeyCodec.last4(parsed.canonical()), plan.id(), name, plan.edition(),
                limit("maxUsers", in.maxUsers(), plan.maxUsers()), limit("maxBranches", in.maxBranches(), plan.maxBranches()),
                limit("maxDevices", in.maxDevices(), plan.maxDevices()),
                limit("maxInvoicesPerMonth", in.maxInvoicesPerMonth(), plan.maxInvoicesPerMonth()), plan.features(), plan.graceDays(),
                in.trial(), starts, ends), staff, now);
        console.describe(id, new LicenseConsoleStore.Buyer(name, gstin, mail, phone, notes), idempotencyKey);
        String summary = "Issued " + plan.code() + " to " + name + ", " + starts + " to " + ends;
        licenses.event(id, "ISSUED", summary, null, staff, now);
        changes.record("LICENSE_ISSUE", id.toString(), cut(summary));
        return new Issued(view(require(id)), key, false);
    }

    /** Sends the key just issued to the buyer. Called after the issue has committed; never fails the request. */
    public boolean emailKey(Licence l, String key) {
        if (key == null || l.buyerEmail() == null || !email.enabled()) {
            return false;
        }
        try {
            email.send(new EmailSender.OutgoingEmail(l.buyerEmail(), "Your Marunthagam license key",
                    "Hello " + l.buyerName() + ",\n\nYour Marunthagam license key (" + l.planName() + ", valid until "
                            + l.expiresAt() + ") is:\n\n    " + key
                            + "\n\nEnter it in Marunthagam under License. Keep this email: the key is not shown again.\n")
                    .using("LICENSE_KEY", EmailSender.values("name", l.buyerName(), "licenseKey", key, "plan", l.planName(),
                            "validUntil", l.expiresAt())));
            return true;
        } catch (RuntimeException e) {
            log.warn("Could not email the license ending {}: {}", l.keyLast4(), e.getClass().getSimpleName());
            return false;
        }
    }

    @Transactional
    public Detail extend(UUID id, long version, LocalDate expiresAt, String reason) {
        var r = begin(id, version, "LICENSE_CHANGE");
        if (expiresAt == null || !expiresAt.isAfter(r.expiresAt()) || expiresAt.isBefore(LocalDate.now(clock))) {
            throw at("expiresAt", bad("SUBSCRIPTION_DATES_INVALID", "Pick a date after the current end date."));
        }
        return save(with(r, r.status(), expiresAt, r.tenantId()), null, "EXTENDED",
                "Extended from " + r.expiresAt() + " to " + expiresAt, reason);
    }

    @Transactional
    public Detail changePlan(UUID id, long version, UUID planId, String reason) {
        var r = begin(id, version, "LICENSE_CHANGE");
        PlanRow p = plan(planId);
        var next = new LicenseConsoleStore.Row(r.id(), r.keyLast4(), p.id(), p.code(), p.name(), r.buyerName(),
                r.buyerGstin(), r.buyerEmail(), r.buyerPhone(), p.edition(), p.maxUsers(), p.maxBranches(),
                p.maxDevices(), p.maxInvoicesPerMonth(), p.features(), p.graceDays(), r.trial(), r.startsAt(),
                r.expiresAt(), r.status(), r.tenantId(), r.tenantName(), r.activatedAt(), r.notes(), r.createdAt(),
                r.version());
        return save(next, null, "PLAN_CHANGED", "Plan changed from " + r.planCode() + " to " + p.code(), reason);
    }

    @Transactional
    public Detail suspend(UUID id, long version, String reason) {
        var r = begin(id, version, "LICENSE_CHANGE");
        if (!"ACTIVE".equals(r.status())) {
            throw conflict("Only an active license can be suspended.");
        }
        return save(with(r, "SUSPENDED", r.expiresAt(), r.tenantId()), null, "SUSPENDED", "Suspended", reason);
    }

    @Transactional
    public Detail resume(UUID id, long version, String reason) {
        var r = begin(id, version, "LICENSE_CHANGE");
        if (!"SUSPENDED".equals(r.status())) {
            throw conflict("Only a suspended license can be resumed.");
        }
        return save(with(r, "ACTIVE", r.expiresAt(), r.tenantId()), null, "RESUMED", "Resumed", reason);
    }

    @Transactional
    public Detail revoke(UUID id, long version, String reason) {
        var r = begin(id, version, "LICENSE_REVOKE");
        return save(with(r, "REVOKED", r.expiresAt(), r.tenantId()), null, "REVOKED", "Revoked", reason);
    }

    /** A new key for the same licence; the old one stops working at once. */
    @Transactional
    public Issued reissue(UUID id, long version, String reason) {
        var r = begin(id, version, "LICENSE_CHANGE");
        String key = LicenseKeyCodec.generate(random);
        var parsed = LicenseKeyCodec.parse(key);
        var next = new LicenseConsoleStore.Row(r.id(), LicenseKeyCodec.last4(parsed.canonical()), r.planId(),
                r.planCode(), r.planName(), r.buyerName(), r.buyerGstin(), r.buyerEmail(), r.buyerPhone(),
                r.edition(), r.maxUsers(), r.maxBranches(), r.maxDevices(), r.maxInvoicesPerMonth(), r.features(),
                r.graceDays(), r.trial(), r.startsAt(), r.expiresAt(), r.status(), r.tenantId(), r.tenantName(),
                r.activatedAt(), r.notes(), r.createdAt(), r.version());
        Detail saved = save(next, hasher.hash(parsed.canonical()), "KEY_REISSUED",
                "New key ending " + next.keyLast4() + " replaces " + r.keyLast4(), reason);
        return new Issued(saved.licence(), key, false);
    }

    @Transactional
    public Detail transfer(UUID id, long version, UUID tenantId, String reason) {
        var r = begin(id, version, "LICENSE_TRANSFER");
        if (r.tenantId() == null) {
            throw conflict("This key hasn't been activated: give it to the buyer instead.");
        }
        String target = tenantId == null ? null : subscriptions.tenantName(tenantId).orElse(null);
        if (target == null) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "PLATFORM_TENANT_NOT_FOUND", "This business doesn't exist.");
        }
        if (tenantId.equals(r.tenantId()) || console.tenantHasLiveLicense(tenantId)) {
            throw at("tenantId", conflict("That business already has a license."));
        }
        endSubscription(r.tenantId());
        return save(with(r, r.status(), r.expiresAt(), tenantId), null, "TRANSFERRED",
                "Transferred from " + r.tenantName() + " to " + target, reason);
    }

    // ---- helpers

    private LicenseConsoleStore.Row begin(UUID id, long version, String action) {
        access.require(MANAGE);
        var r = require(id);
        if ("REVOKED".equals(r.status())) {
            throw conflict("This license was revoked and can't be changed.");
        }
        if (r.version() != version) {
            throw stale();
        }
        privileged.require(action, id, r.buyerName());
        return r;
    }

    private Detail save(LicenseConsoleStore.Row next, byte[] newHash, String type, String what, String rawReason) {
        String reason = text("reason", rawReason, 3, 300, "Give a reason of 3 to 300 characters.");
        Instant now = clock.instant();
        UUID staff = access.requireUserId();
        if (!console.update(next, newHash, staff, now)) {
            throw stale();
        }
        if (next.tenantId() != null && !"REVOKED".equals(next.status()) && !"SCHEDULED".equals(next.status())) {
            applySubscription(next, staff, now);
        }
        licenses.event(next.id(), type, what, reason, staff, now);
        changes.record("LICENSE_" + type, next.id().toString(), cut(what + " (" + next.buyerName() + "): " + reason));
        return detail(require(next.id()));
    }

    /** The business's plan snapshot follows its licence. */
    private void applySubscription(LicenseConsoleStore.Row l, UUID staff, Instant now) {
        var existing = subscriptions.find(l.tenantId()).orElse(null);
        var next = new SubscriptionStore.Row(existing == null ? Uuids.v7() : existing.id(), l.tenantId(), l.planId(),
                l.planCode(), l.planName(), l.edition(), l.maxUsers(), l.maxBranches(), l.maxDevices(),
                l.maxInvoicesPerMonth(), l.features(), l.graceDays(), l.trial(), l.startsAt(), l.expiresAt(),
                existing == null ? -1 : existing.version());
        if (existing == null) {
            subscriptions.insert(next, staff, now);
        } else if (!subscriptions.update(next, staff, now)) {
            throw stale();
        }
    }

    /** A business the licence leaves keeps its data; its plan ends today. */
    private void endSubscription(UUID tenantId) {
        var s = subscriptions.find(tenantId).orElse(null);
        LocalDate today = LocalDate.now(clock);
        if (s == null || !s.endsOn().isAfter(today)) {
            return;
        }
        var ended = new SubscriptionStore.Row(s.id(), tenantId, s.planId(), s.planCode(), s.planName(), s.edition(),
                s.maxUsers(), s.maxBranches(), s.maxDevices(), s.maxInvoicesPerMonth(), s.features(), s.graceDays(),
                s.trial(), s.startsOn().isAfter(today) ? today : s.startsOn(), today, s.version());
        if (!subscriptions.update(ended, access.requireUserId(), clock.instant())) {
            throw stale();
        }
    }

    private static LicenseConsoleStore.Row with(LicenseConsoleStore.Row r, String status, LocalDate expiresAt,
            UUID tenantId) {
        return new LicenseConsoleStore.Row(r.id(), r.keyLast4(), r.planId(), r.planCode(), r.planName(), r.buyerName(),
                r.buyerGstin(), r.buyerEmail(), r.buyerPhone(), r.edition(), r.maxUsers(), r.maxBranches(),
                r.maxDevices(), r.maxInvoicesPerMonth(), r.features(), r.graceDays(), r.trial(), r.startsAt(),
                expiresAt, status, tenantId, r.tenantName(), r.activatedAt(), r.notes(), r.createdAt(), r.version());
    }

    private LicenseConsoleStore.Row require(UUID id) {
        return console.find(id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "SUBSCRIPTION_LICENSE_NOT_FOUND", "This license doesn't exist."));
    }

    private Detail detail(LicenseConsoleStore.Row r) {
        return new Detail(view(r), console.events(r.id()), console.attempts(r.id()));
    }

    private PlanRow plan(UUID id) {
        PlanRow p = id == null ? null : plans.find(id).orElse(null);
        if (p == null) {
            throw at("planId", bad("SUBSCRIPTION_PLAN_REQUIRED", "Choose a plan."));
        }
        if (!onSale(p, LocalDate.now(clock))) {
            throw at("planId", new MarunthagamException(HttpStatus.CONFLICT, "SUBSCRIPTION_PLAN_NOT_ON_SALE",
                    "This plan isn't on sale today. Choose another plan."));
        }
        return p;
    }

    private static boolean onSale(PlanRow p, LocalDate today) {
        return p.active() && !today.isBefore(p.validFrom()) && (p.validTo() == null || !today.isAfter(p.validTo()));
    }

    private static Integer limit(String field, Integer override, Integer fromPlan) {
        if (override != null && (override < 1 || override > 1_000_000)) {
            throw at(field, bad("SUBSCRIPTION_LICENSE_LIMIT_INVALID", "A limit must be between 1 and 1,000,000."));
        }
        return override == null ? fromPlan : override;
    }

    private static String text(String field, String raw, int min, int max, String message) {
        String v = raw == null ? "" : raw.trim();
        if (v.length() < min || v.length() > max || CONTROL.matcher(v).find()) {
            throw at(field, bad("SUBSCRIPTION_LICENSE_TEXT_INVALID", message));
        }
        return v;
    }

    private static String optional(String field, String raw, Pattern rule, String message) {
        String v = raw == null ? "" : raw.trim();
        if (v.isEmpty()) {
            return null;
        }
        if (v.length() > 254 || !rule.matcher(v).matches()) {
            throw at(field, bad("SUBSCRIPTION_LICENSE_BUYER_INVALID", message));
        }
        return v;
    }

    /** Names the field an error belongs to, so the screen shows it beside that field. */
    static MarunthagamException at(String field, MarunthagamException e) {
        return e.setProperty("errors", List.of(java.util.Map.of("field", field, "message", e.getMessage())));
    }

    private static String cut(String s) {
        return s.length() > 300 ? s.substring(0, 300) : s;
    }

    private static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }

    private static MarunthagamException conflict(String message) {
        return new MarunthagamException(HttpStatus.CONFLICT, "SUBSCRIPTION_LICENSE_STATE_INVALID", message);
    }

    private static MarunthagamException stale() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "Someone else changed this just now. Reload to see the latest and try again.");
    }

    private static Licence view(LicenseConsoleStore.Row r) {
        return new Licence(r.id(), r.keyLast4(), r.planId(), r.planCode(), r.planName(), r.buyerName(), r.buyerGstin(),
                r.buyerEmail(), r.buyerPhone(), r.edition(), r.maxUsers(), r.maxBranches(), r.maxDevices(),
                r.maxInvoicesPerMonth(), r.features(), r.graceDays(), r.trial(), r.startsAt(), r.expiresAt(),
                r.status(), r.tenantId(), r.tenantName(), r.activatedAt(), r.notes(), r.createdAt(), r.version());
    }
}
