package com.setupsworks.meno.modules.payment.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.common.persistence.Uuids;
import com.setupsworks.meno.modules.audit.api.AuditAction;
import com.setupsworks.meno.modules.audit.api.AuditEntity;
import com.setupsworks.meno.modules.audit.api.AuditEvent;
import com.setupsworks.meno.modules.audit.api.AuditRecorder;
import com.setupsworks.meno.modules.party.api.MergedParty;
import com.setupsworks.meno.modules.party.api.SupplierLookup;
import com.setupsworks.meno.modules.payment.domain.BankAccountCipher;
import com.setupsworks.meno.modules.payment.repository.SupplierBankStore;
import com.setupsworks.meno.modules.platform.api.ReferenceLookup;
import com.setupsworks.meno.modules.tenancy.api.SettingsFacade;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A supplier's bank account (PTY-01). Read needs {@code party.supplier.view}, change needs {@code party.bank.manage}.
 * The number (9 to 18 digits, typed twice) is encrypted before it is stored and is never returned, logged or audited.
 * Saving again replaces the account, with If-Match = its version, so nobody overwrites a change they have not seen.
 */
@Service
public class SupplierBankService {

    public static final String VIEW = "party.supplier.view";
    public static final String MANAGE = "party.bank.manage";
    public static final String APPROVE = "party.bank.approve";
    public static final String APPROVAL_SETTING = "party.bank_approval_enabled";

    private static final Pattern IFSC = Pattern.compile("^[A-Z]{4}0[A-Z0-9]{6}$");
    private static final Pattern NUMBER = Pattern.compile("^[0-9]{9,18}$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final int NAME_MAX = 200;

    private final SupplierBankStore store;
    private final SupplierLookup suppliers;
    private final BankAccountCipher cipher;
    private final ReferenceLookup reference;
    private final PermissionChecker permissions;
    private final SettingsFacade settings;
    private final AuditRecorder audit;
    private final Clock clock;

    SupplierBankService(SupplierBankStore store, SupplierLookup suppliers, BankAccountCipher cipher,
            ReferenceLookup reference, PermissionChecker permissions, SettingsFacade settings, AuditRecorder audit,
            Clock clock) {
        this.store = store;
        this.suppliers = suppliers;
        this.cipher = cipher;
        this.reference = reference;
        this.permissions = permissions;
        this.settings = settings;
        this.audit = audit;
        this.clock = clock;
    }

    public record SupplierBankAccount(String holderName, String ifsc, String bankName, String branchName,
            String accountLast4, Instant updatedAt, long version) {
    }

    /** A change waiting for a second person. {@code mine}: the signed-in person asked for it (so can withdraw, not approve it). */
    public record PendingBankChange(UUID id, String holderName, String ifsc, String bankName, String branchName,
            String accountLast4, Instant requestedAt, boolean mine) {
    }

    /** {@code account} is null while the supplier has none; {@code pending} is null when no change is waiting. */
    public record SupplierBank(SupplierBankAccount account, PendingBankChange pending, boolean approvalRequired) {
    }

    @Transactional(readOnly = true)
    public SupplierBank get(UUID supplierId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        supplier(tenantId, supplierId);
        return current(tenantId, supplierId);
    }

    private SupplierBank current(UUID tenantId, UUID supplierId) {
        UUID me = TenantContext.userId().orElse(null);
        return new SupplierBank(store.find(tenantId, supplierId).map(SupplierBankService::view).orElse(null),
                store.pendingChange(tenantId, supplierId).map(c -> new PendingBankChange(c.id(), c.holderName(), c.ifsc(),
                        c.bankName(), c.branchName(), c.last4(), c.requestedAt(), c.requestedBy().equals(me))).orElse(null),
                settings.flag(APPROVAL_SETTING));
    }

    /** {@code version} is the account being replaced; null only when the supplier has none yet. */
    @Transactional
    public SupplierBank save(UUID supplierId, BankAccountService.NewAccount in, Long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        SupplierLookup.SupplierRef supplier = supplier(tenantId, supplierId);
        if (supplier.merged()) {
            throw MergedParty.refusal();
        }
        String holder = name(in.holderName(), "PAYMENT_BANK_HOLDER_INVALID", "Enter the account holder's name.");
        String ifsc = in.ifsc() == null ? "" : in.ifsc().trim().toUpperCase(Locale.ROOT);
        if (!IFSC.matcher(ifsc).matches()) {
            throw bad("PAYMENT_BANK_IFSC_INVALID", "Enter an 11-character IFSC like HDFC0001234.");
        }
        String number = in.accountNumber() == null ? "" : in.accountNumber().trim();
        if (!NUMBER.matcher(number).matches()) {
            throw bad("PAYMENT_BANK_NUMBER_INVALID", "Enter an account number of 9 to 18 digits.");
        }
        if (!number.equals(in.confirmAccountNumber() == null ? "" : in.confirmAccountNumber().trim())) {
            throw bad("PAYMENT_BANK_NUMBER_MISMATCH", "The two account numbers don't match.");
        }
        var known = reference.ifsc(ifsc);
        String bank = known.map(ReferenceLookup.Ifsc::bank)
                .orElseGet(() -> name(in.bankName(), "PAYMENT_BANK_NAME_REQUIRED", "Enter the bank's name."));
        String branch = known.map(ReferenceLookup.Ifsc::branch)
                .orElseGet(() -> name(in.branchName(), "PAYMENT_BANK_BRANCH_REQUIRED", "Enter the branch."));

        store.lock(tenantId, supplierId);
        SupplierBankStore.Row current = store.find(tenantId, supplierId).orElse(null);
        if (current == null ? version != null : version == null || current.version() != version) {
            throw new MenoException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        UUID id = current == null ? Uuids.v7() : current.id();
        if (settings.flag(APPROVAL_SETTING)) {
            return requestChange(tenantId, supplier, current, id, holder, ifsc, bank, branch, number);
        }
        String last4 = number.substring(number.length() - 4);
        BankAccountCipher.Sealed sealed = cipher.seal(tenantId, id, number);
        SupplierBankStore.Row next = new SupplierBankStore.Row(id, holder, ifsc, bank, branch, last4, clock.instant(), 0);
        UUID userId = TenantContext.userId().orElse(null);
        if (current == null) {
            store.insert(tenantId, supplierId, next, sealed, userId);
        } else {
            store.replace(tenantId, supplierId, next, sealed, userId);
        }
        SupplierBankStore.Row saved = store.find(tenantId, supplierId).orElseThrow();
        AuditEvent event = AuditEvent.of(current == null ? AuditAction.CREATE : AuditAction.UPDATE,
                AuditEntity.BANK_ACCOUNT, id,
                (current == null ? "Added" : "Changed") + " bank account of supplier " + supplier.name()
                        + ", ending " + last4);
        audit.record(current == null ? event.after(auditValues(saved))
                : event.before(auditValues(current)).after(auditValues(saved)));
        return current(tenantId, supplierId);
    }

    /** Maker: the change waits; the account in use stays as it is until a second person approves. */
    private SupplierBank requestChange(UUID tenantId, SupplierLookup.SupplierRef supplier, SupplierBankStore.Row current,
            UUID targetId, String holder, String ifsc, String bank, String branch, String number) {
        UUID me = TenantContext.userId().orElseThrow(() -> new MenoException(HttpStatus.FORBIDDEN,
                "COMMON_PERMISSION_DENIED", "You don't have permission to do this."));
        if (store.pendingChange(tenantId, supplier.id()).isPresent()) {
            throw new MenoException(HttpStatus.CONFLICT, "PAYMENT_BANK_CHANGE_PENDING",
                    "A change to this account is already waiting for approval. Withdraw it or have it decided first.");
        }
        Instant now = clock.instant();
        UUID id = Uuids.v7();
        store.insertChange(tenantId, new SupplierBankStore.Change(id, supplier.id(), targetId,
                current == null ? null : current.version(), holder, ifsc, bank, branch,
                number.substring(number.length() - 4), "PENDING", me, now, cipher.seal(tenantId, targetId, number)));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BANK_ACCOUNT, id, "Asked to change the bank account of supplier "
                + supplier.name() + " to one ending " + number.substring(number.length() - 4) + ", waiting for approval"));
        return current(tenantId, supplier.id());
    }

    /** Checker: a different person with approval rights accepts the change, and it replaces the account. */
    @Transactional
    public SupplierBank approve(UUID supplierId, UUID changeId) {
        permissions.require(APPROVE);
        UUID tenantId = TenantContext.requireTenantId();
        SupplierLookup.SupplierRef supplier = supplier(tenantId, supplierId);
        if (supplier.merged()) {
            throw MergedParty.refusal();
        }
        store.lock(tenantId, supplierId);
        SupplierBankStore.Change change = waiting(tenantId, supplierId, changeId);
        UUID me = TenantContext.userId().orElse(null);
        if (change.requestedBy().equals(me)) {
            throw new MenoException(HttpStatus.FORBIDDEN, "PAYMENT_BANK_SELF_APPROVAL",
                    "Someone else has to approve a change you asked for.");
        }
        SupplierBankStore.Row old = store.find(tenantId, supplierId).orElse(null);
        if (old == null ? change.baseVersion() != null : change.baseVersion() == null || old.version() != change.baseVersion()) {
            throw new MenoException(HttpStatus.CONFLICT, "PAYMENT_BANK_CHANGE_STALE",
                    "The account changed after this request was made. Ask for the change again.");
        }
        if (!store.decide(tenantId, changeId, "APPROVED", me, null, clock.instant())) {
            throw new MenoException(HttpStatus.CONFLICT, "PAYMENT_BANK_CHANGE_CLOSED", "This change was already decided.");
        }
        SupplierBankStore.Row next = new SupplierBankStore.Row(change.targetAccountId(), change.holderName(), change.ifsc(),
                change.bankName(), change.branchName(), change.last4(), clock.instant(), 0);
        if (old == null) {
            store.insert(tenantId, supplierId, next, change.sealed(), me);
        } else {
            store.replace(tenantId, supplierId, next, change.sealed(), me);
        }
        SupplierBankStore.Row saved = store.find(tenantId, supplierId).orElseThrow();
        AuditEvent event = AuditEvent.of(old == null ? AuditAction.CREATE : AuditAction.UPDATE, AuditEntity.BANK_ACCOUNT,
                saved.id(), "Approved the bank account of supplier " + supplier.name() + ", ending " + change.last4());
        audit.record(old == null ? event.after(auditValues(saved)) : event.before(auditValues(old)).after(auditValues(saved)));
        return current(tenantId, supplierId);
    }

    /** Checker says no. The account in use stays; the maker can ask again. */
    @Transactional
    public SupplierBank reject(UUID supplierId, UUID changeId, String note) {
        permissions.require(APPROVE);
        UUID tenantId = TenantContext.requireTenantId();
        SupplierLookup.SupplierRef supplier = supplier(tenantId, supplierId);
        store.lock(tenantId, supplierId);
        SupplierBankStore.Change change = waiting(tenantId, supplierId, changeId);
        UUID me = TenantContext.userId().orElse(null);
        if (change.requestedBy().equals(me)) {
            throw new MenoException(HttpStatus.FORBIDDEN, "PAYMENT_BANK_SELF_APPROVAL",
                    "Someone else has to decide a change you asked for. You can withdraw it instead.");
        }
        String reason = note == null || note.isBlank() ? null : name(note, "PAYMENT_BANK_NOTE_INVALID", "Keep the reason under 200 characters.");
        store.decide(tenantId, changeId, "REJECTED", me, reason, clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BANK_ACCOUNT, changeId,
                "Rejected the bank change of supplier " + supplier.name() + ", ending " + change.last4()));
        return current(tenantId, supplierId);
    }

    /** The maker takes the request back. */
    @Transactional
    public SupplierBank withdraw(UUID supplierId, UUID changeId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        SupplierLookup.SupplierRef supplier = supplier(tenantId, supplierId);
        store.lock(tenantId, supplierId);
        SupplierBankStore.Change change = waiting(tenantId, supplierId, changeId);
        UUID me = TenantContext.userId().orElse(null);
        if (!change.requestedBy().equals(me)) {
            throw new MenoException(HttpStatus.FORBIDDEN, "PAYMENT_BANK_NOT_YOURS", "Only the person who asked can withdraw it.");
        }
        store.decide(tenantId, changeId, "WITHDRAWN", me, null, clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BANK_ACCOUNT, changeId,
                "Withdrew the bank change of supplier " + supplier.name() + ", ending " + change.last4()));
        return current(tenantId, supplierId);
    }

    private SupplierBankStore.Change waiting(UUID tenantId, UUID supplierId, UUID changeId) {
        SupplierBankStore.Change change = store.change(tenantId, supplierId, changeId).orElseThrow(() -> new MenoException(
                HttpStatus.NOT_FOUND, "PAYMENT_BANK_CHANGE_NOT_FOUND", "This bank change doesn't exist."));
        if (!"PENDING".equals(change.status())) {
            throw new MenoException(HttpStatus.CONFLICT, "PAYMENT_BANK_CHANGE_CLOSED", "This change was already decided.");
        }
        return change;
    }

    private SupplierLookup.SupplierRef supplier(UUID tenantId, UUID id) {
        return suppliers.find(tenantId, id).orElseThrow(() -> new MenoException(HttpStatus.NOT_FOUND,
                "PAYMENT_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
    }

    private static String name(String raw, String code, String message) {
        String s = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (s.isEmpty() || s.length() > NAME_MAX || CONTROL.matcher(s).find()) {
            throw bad(code, message);
        }
        return s;
    }

    private static Map<String, Object> auditValues(SupplierBankStore.Row r) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("holderName", r.holderName());
        values.put("ifsc", r.ifsc());
        values.put("bankName", r.bankName());
        values.put("branchName", r.branchName());
        values.put("accountLast4", r.last4());
        return values;
    }

    private static SupplierBankAccount view(SupplierBankStore.Row r) {
        return new SupplierBankAccount(r.holderName(), r.ifsc(), r.bankName(), r.branchName(), r.last4(),
                r.updatedAt(), r.version());
    }

    private static MenoException bad(String code, String message) {
        return new MenoException(HttpStatus.BAD_REQUEST, code, message);
    }
}
