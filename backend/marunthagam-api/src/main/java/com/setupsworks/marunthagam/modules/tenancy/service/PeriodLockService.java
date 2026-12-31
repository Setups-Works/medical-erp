package com.setupsworks.marunthagam.modules.tenancy.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.tenancy.api.CompanyDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.PeriodLocks;
import com.setupsworks.marunthagam.modules.tenancy.repository.PeriodLockStore;
import com.setupsworks.marunthagam.modules.tenancy.repository.PeriodLockStore.Lock;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Period lock (PLT-23): close a date range of a company's books. Reading needs tenancy.periodlock.view, locking tenancy.periodlock.manage, unlocking
 * tenancy.periodlock.unlock plus a reason of 3 to 200 characters (the owner's permission by default). Builder's rules (confidence C, RESEARCHED_ANSWERS.md): a range runs
 * from a day to a day not after today (no locking the future), at most {@code meno.tenancy.period-lock.max-days} (366) days, and may not overlap a range that is still locked
 * for the same company; a lock is never deleted, an unlock keeps the row with who, when and why; both are audited. The check {@link #requireOpen} is called where vouchers are
 * written, so a sale, purchase, receipt, payment, return note or cash entry dated in a locked range is refused, and a reversal of one is refused too.
 */
@Service
public class PeriodLockService implements PeriodLocks {

    public static final String VIEW = "tenancy.periodlock.view";
    public static final String MANAGE = "tenancy.periodlock.manage";
    public static final String UNLOCK = "tenancy.periodlock.unlock";
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    /** Limits that are configuration, not code. */
    @ConfigurationProperties("meno.tenancy.period-lock")
    public record Properties(@DefaultValue("366") int maxDays) {
    }

    @Schema(name = "PeriodLock")
    public record LockView(UUID id, UUID companyId, String companyName, LocalDate fromDate, LocalDate toDate, String status, String note, java.time.Instant lockedAt, java.time.Instant unlockedAt, String unlockReason, long version) {
    }

    @Schema(name = "PeriodLockCompany")
    public record CompanyView(UUID id, String name) {
    }

    @Schema(name = "PeriodLockList")
    public record Locks(LocalDate today, int maxDays, List<CompanyView> companies, List<LockView> items) {
    }

    private final PeriodLockStore store;
    private final CompanyDirectory companies;
    private final Properties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    PeriodLockService(PeriodLockStore store, CompanyDirectory companies, Properties properties, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.companies = companies;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** What the writers of the books call; no permission check (it runs inside a document's own transaction). */
    @Override
    @Transactional(propagation = Propagation.SUPPORTS, readOnly = true)
    public void requireOpen(UUID tenantId, UUID branchId, LocalDate date) {
        store.covering(tenantId, branchId, date).ifPresent(l -> {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PERIOD_LOCKED", "The books are locked from " + l.from() + " to " + l.to() + ", so nothing can be posted, back-dated or reversed on " + date
                    + ". Ask the owner to unlock the period first.");
        });
    }

    @Override
    @Transactional
    public UUID lockRange(UUID tenantId, UUID companyId, LocalDate from, LocalDate to, String note) {
        return store.insert(tenantId, companyId, from, to, note, TenantContext.userId().orElse(null), clock.instant());
    }

    @Override
    @Transactional
    public void unlockRange(UUID tenantId, UUID lockId, String reason) {
        store.find(tenantId, lockId, true).filter(l -> "LOCKED".equals(l.status())).ifPresent(l -> store.unlock(tenantId, lockId, reason, TenantContext.userId().orElse(null), clock.instant()));
    }

    @Transactional(readOnly = true)
    public Locks list(UUID companyId, String status) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String st = status == null || status.isBlank() || status.equalsIgnoreCase("ALL") ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !st.equals("LOCKED") && !st.equals("UNLOCKED")) {
            throw bad("PERIOD_LOCK_STATUS_INVALID", "Status must be LOCKED, UNLOCKED or ALL.", "status");
        }
        return new Locks(LocalDate.now(clock.withZone(ZONE)), properties.maxDays(), companies.registrations().stream().map(c -> new CompanyView(c.id(), c.tradeName() != null && !c.tradeName().isBlank() ? c.tradeName() : c.legalName())).toList(),
                store.list(tenantId, companyId, st).stream().map(PeriodLockService::view).toList());
    }

    @Transactional
    public LockView lock(UUID companyId, LocalDate from, LocalDate to, String noteText) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        if (companyId == null || !store.companyExists(tenantId, companyId)) {
            throw bad("PERIOD_LOCK_COMPANY_INVALID", "Choose one of your companies.", "companyId");
        }
        if (from == null || to == null || from.isAfter(to)) {
            throw bad("PERIOD_LOCK_RANGE_INVALID", "Choose a first and a last day, the first not after the last.", "fromDate");
        }
        if (to.isAfter(today)) {
            throw bad("PERIOD_LOCK_FUTURE", "You can lock up to today, not a future day.", "toDate");
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > properties.maxDays()) {
            throw bad("PERIOD_LOCK_TOO_LONG", "Lock at most " + properties.maxDays() + " days at a time.", "toDate");
        }
        String note = noteText == null || noteText.isBlank() ? null : noteText.strip().replaceAll("\\s+", " ");
        if (note != null && (note.length() > 200 || CONTROL.matcher(note).find())) {
            throw bad("PERIOD_LOCK_NOTE_INVALID", "Keep the note to 200 characters, on one line.", "note");
        }
        if (store.overlaps(tenantId, companyId, from, to)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PERIOD_LOCK_OVERLAP", "Part of this period is already locked for this company.").setProperty("field", "fromDate");
        }
        UUID id = store.insert(tenantId, companyId, from, to, note, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PERIOD_LOCK, id, "Locked the books from " + from + " to " + to).after(Map.of("from", from.toString(), "to", to.toString())));
        return view(store.find(tenantId, id, false).orElseThrow());
    }

    @Transactional
    public LockView unlock(UUID id, String reasonText, String ifMatch) {
        permissions.require(UNLOCK);
        UUID tenantId = TenantContext.requireTenantId();
        Lock l = store.find(tenantId, id, true).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PERIOD_LOCK_NOT_FOUND", "This lock doesn't exist."));
        if (Versions.fromIfMatch(ifMatch) != l.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (!"LOCKED".equals(l.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PERIOD_LOCK_NOT_LOCKED", "This period is already unlocked.");
        }
        String reason = reasonText == null ? "" : reasonText.strip().replaceAll("\\s+", " ");
        if (reason.length() < 3 || reason.length() > 200 || CONTROL.matcher(reason).find()) {
            throw bad("PERIOD_LOCK_REASON_INVALID", "Say why it is unlocked, in 3 to 200 characters.", "reason");
        }
        store.unlock(tenantId, id, reason, TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PERIOD_LOCK, id, "Unlocked the books from " + l.from() + " to " + l.to() + ": " + reason).before(Map.of("status", "LOCKED")).after(Map.of("status", "UNLOCKED", "reason", reason)));
        return view(store.find(tenantId, id, false).orElseThrow());
    }

    private static LockView view(Lock l) {
        return new LockView(l.id(), l.companyId(), l.companyName(), l.from(), l.to(), l.status(), l.note(), l.lockedAt(), l.unlockedAt(), l.unlockReason(), l.version());
    }

    private static MarunthagamException bad(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }
}
