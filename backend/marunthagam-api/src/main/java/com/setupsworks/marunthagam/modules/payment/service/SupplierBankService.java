package com.setupsworks.marunthagam.modules.payment.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.party.api.MergedParty;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.payment.domain.BankAccountCipher;
import com.setupsworks.marunthagam.modules.payment.domain.SupplierBankAccount;
import com.setupsworks.marunthagam.modules.payment.domain.SupplierBankChange;
import com.setupsworks.marunthagam.modules.payment.dto.request.SupplierBankRequest;
import com.setupsworks.marunthagam.modules.payment.dto.response.SupplierBankResponse;
import com.setupsworks.marunthagam.modules.payment.mapper.BankAccountMapper;
import com.setupsworks.marunthagam.modules.payment.repository.SupplierBankAccountRepository;
import com.setupsworks.marunthagam.modules.payment.repository.SupplierBankChangeRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A supplier's bank accounts (PTY-01, PTY-20). The number (9 to 18 digits, typed twice) is encrypted before it is stored
 * and is never returned, logged or audited. Saving again replaces the main account, with If-Match = its version, so
 * nobody overwrites a change they have not seen. While the approval setting is on, a change waits for a second person.
 */
@Service
public class SupplierBankService {

    public static final String MANAGE = "party.bank.manage";
    public static final String APPROVE = "party.bank.approve";
    static final String MAX_SETTING = "party.bank_max_accounts";
    static final String APPROVAL_SETTING = "party.bank_approval_enabled";

    private final SupplierBankAccountRepository accounts;
    private final SupplierBankChangeRepository changes;
    private final BankAccountMapper mapper;
    private final SupplierLookup suppliers;
    private final BankAccountCipher cipher;
    private final BankDetailsCheck check;
    private final PermissionChecker permissions;
    private final SettingsFacade settings;
    private final AuditRecorder audit;
    private final Clock clock;

    SupplierBankService(SupplierBankAccountRepository accounts, SupplierBankChangeRepository changes,
            BankAccountMapper mapper, SupplierLookup suppliers, BankAccountCipher cipher, BankDetailsCheck check,
            PermissionChecker permissions, SettingsFacade settings, AuditRecorder audit, Clock clock) {
        this.accounts = accounts;
        this.changes = changes;
        this.mapper = mapper;
        this.suppliers = suppliers;
        this.cipher = cipher;
        this.check = check;
        this.permissions = permissions;
        this.settings = settings;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public SupplierBankResponse get(UUID supplierId) {
        UUID tenantId = TenantContext.requireTenantId();
        return current(tenantId, supplier(tenantId, supplierId).id());
    }

    /** {@code version} is the account being replaced; null only when the supplier has none yet. */
    @Transactional
    public SupplierBankResponse save(UUID supplierId, SupplierBankRequest request, Long version) {
        UUID tenantId = TenantContext.requireTenantId();
        SupplierRef supplier = changeable(tenantId, supplierId);
        BankDetailsCheck.Checked in = checked(request);
        lock(tenantId, supplierId);
        SupplierBankAccount account = accounts.findPrimary(tenantId, supplierId).orElse(null);
        if (account == null ? version != null : version == null || account.getVersion() != version) {
            throw PaymentErrors.stale();
        }
        if (settings.flag(APPROVAL_SETTING)) {
            return account == null
                    ? requestChange(tenantId, supplier, SupplierBankChange.Kind.REPLACE, null, null, in)
                    : requestChange(tenantId, supplier, SupplierBankChange.Kind.REPLACE, account.getId(),
                            account.getVersion(), in);
        }
        UUID me = TenantContext.userId().orElse(null);
        String ending = " bank account of supplier " + supplier.name() + ", ending " + in.details().last4();
        if (account == null) {
            SupplierBankAccount added = accounts.saveAndFlush(account(tenantId, supplierId, in, true));
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BANK_ACCOUNT, added.getId(), "Added" + ending)
                    .after(auditValues(added)));
        } else {
            Map<String, Object> before = auditValues(account);
            account.replace(in.details(), cipher.seal(tenantId, account.getId(), in.number()), in.upiId(), me,
                    clock.instant());
            accounts.saveAndFlush(account);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BANK_ACCOUNT, account.getId(),
                    "Changed" + ending).before(before).after(auditValues(account)));
        }
        return current(tenantId, supplierId);
    }

    /** An extra account (after the main one). Waits for a second person when approval is on. */
    @Transactional
    public SupplierBankResponse addAccount(UUID supplierId, SupplierBankRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        SupplierRef supplier = changeable(tenantId, supplierId);
        BankDetailsCheck.Checked in = checked(request);
        lock(tenantId, supplierId);
        if (accounts.findPrimary(tenantId, supplierId).isEmpty()) {
            throw PaymentErrors.conflict("PAYMENT_BANK_PRIMARY_FIRST", "Add the main bank account first.");
        }
        int max = settings.number(MAX_SETTING);
        if (accounts.countByTenantIdAndSupplierId(tenantId, supplierId) >= max) {
            throw PaymentErrors.refused("PAYMENT_BANK_TOO_MANY",
                    "A supplier can have up to " + max + " bank accounts.");
        }
        if (settings.flag(APPROVAL_SETTING)) {
            return requestChange(tenantId, supplier, SupplierBankChange.Kind.ADD, null, null, in);
        }
        SupplierBankAccount added = accounts.saveAndFlush(account(tenantId, supplierId, in, false));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BANK_ACCOUNT, added.getId(),
                "Added another bank account of supplier " + supplier.name() + ", ending " + in.details().last4())
                .after(auditValues(added)));
        return current(tenantId, supplierId);
    }

    /** Removes an extra account. The main account is replaced, never removed. */
    @Transactional
    public SupplierBankResponse removeAccount(UUID supplierId, UUID accountId) {
        UUID tenantId = TenantContext.requireTenantId();
        SupplierRef supplier = changeable(tenantId, supplierId);
        lock(tenantId, supplierId);
        SupplierBankAccount account = account(tenantId, supplierId, accountId);
        if (account.isPrimary()) {
            throw PaymentErrors.conflict("PAYMENT_BANK_PRIMARY_KEPT",
                    "The main account can't be removed. Make another account the main one first, or replace it.");
        }
        accounts.delete(account);
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.BANK_ACCOUNT, accountId,
                "Removed a bank account of supplier " + supplier.name() + ", ending " + account.getDetails().last4())
                .before(auditValues(account)));
        return current(tenantId, supplierId);
    }

    /** Payments go to the main account, so changing which one it is needs the approver when approval is on. */
    @Transactional
    public SupplierBankResponse makePrimary(UUID supplierId, UUID accountId) {
        permissions.require(settings.flag(APPROVAL_SETTING) ? APPROVE : MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        SupplierRef supplier = changeable(tenantId, supplierId);
        lock(tenantId, supplierId);
        SupplierBankAccount account = account(tenantId, supplierId, accountId);
        if (account.isPrimary()) {
            return current(tenantId, supplierId);
        }
        SupplierBankAccount old = accounts.findPrimary(tenantId, supplierId).orElseThrow();
        UUID me = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        // The old one goes first: only one row per supplier may be the primary.
        old.setPrimary(false, me, now);
        accounts.saveAndFlush(old);
        account.setPrimary(true, me, now);
        accounts.saveAndFlush(account);
        String last4 = account.getDetails().last4();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BANK_ACCOUNT, accountId,
                "Made the account ending " + last4 + " the main account of supplier " + supplier.name())
                .before(Map.of("primaryEnding", old.getDetails().last4())).after(Map.of("primaryEnding", last4)));
        return current(tenantId, supplierId);
    }

    /**
     * Maker: the change waits; the account in use stays as it is until a second person approves. {@code targetId} and
     * {@code baseVersion}: the account to replace, or null for a new one.
     */
    private SupplierBankResponse requestChange(UUID tenantId, SupplierRef supplier, SupplierBankChange.Kind kind,
            UUID targetId, Long baseVersion, BankDetailsCheck.Checked in) {
        UUID me = TenantContext.userId().orElseThrow(() -> PaymentErrors.forbidden("COMMON_PERMISSION_DENIED",
                "You don't have permission to do this."));
        if (changes.findWaiting(tenantId, supplier.id()).isPresent()) {
            throw PaymentErrors.conflict("PAYMENT_BANK_CHANGE_PENDING",
                    "A change to this account is already waiting for approval. Withdraw it or have it decided first.");
        }
        UUID target = targetId == null ? Uuids.v7() : targetId;
        SupplierBankChange change = changes.saveAndFlush(new SupplierBankChange(tenantId, supplier.id(), target,
                baseVersion, kind, in.details(), cipher.seal(tenantId, target, in.number()), in.upiId(), me,
                clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BANK_ACCOUNT, change.getId(),
                "Asked to change the bank account of supplier " + supplier.name() + " to one ending "
                        + in.details().last4() + ", waiting for approval"));
        return current(tenantId, supplier.id());
    }

    /** Checker: a different person with approval rights accepts the change, and it replaces the account. */
    @Transactional
    public SupplierBankResponse approve(UUID supplierId, UUID changeId) {
        UUID tenantId = TenantContext.requireTenantId();
        SupplierRef supplier = changeable(tenantId, supplierId);
        lock(tenantId, supplierId);
        SupplierBankChange change = waiting(tenantId, supplierId, changeId);
        UUID me = TenantContext.userId().orElse(null);
        if (change.getRequestedBy().equals(me)) {
            throw selfApproval("Someone else has to approve a change you asked for.");
        }
        SupplierBankAccount old = accounts.findPrimary(tenantId, supplierId).orElse(null);
        requireFresh(tenantId, change, old);
        Instant now = clock.instant();
        change.decide(SupplierBankChange.Status.APPROVED, null, me, now);
        String summary = "Approved the bank account of supplier " + supplier.name() + ", ending "
                + change.getDetails().last4();
        if (change.isExtra() || old == null) {
            SupplierBankAccount added = accounts.saveAndFlush(new SupplierBankAccount(change, me, now));
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BANK_ACCOUNT, added.getId(), summary)
                    .after(auditValues(added)));
        } else {
            Map<String, Object> before = auditValues(old);
            old.replace(change.getDetails(), change.getNumber(), change.getUpiId(), me, now);
            accounts.saveAndFlush(old);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BANK_ACCOUNT, old.getId(), summary)
                    .before(before).after(auditValues(old)));
        }
        return current(tenantId, supplierId);
    }

    /** The accounts must still be as they were when the change was asked for. */
    private void requireFresh(UUID tenantId, SupplierBankChange change, SupplierBankAccount primary) {
        if (change.isExtra()) {
            if (primary == null || accounts.countByTenantIdAndSupplierId(tenantId, change.getSupplierId()) >= settings
                    .number(MAX_SETTING)) {
                throw PaymentErrors.conflict("PAYMENT_BANK_CHANGE_STALE",
                        "The accounts changed after this request was made. Ask for the account again.");
            }
            return;
        }
        Long base = change.getBaseVersion();
        // The number was sealed for one account: it can't become another one that happens to have the same version.
        if (primary == null ? base != null : base == null || primary.getVersion() != base
                || !primary.getId().equals(change.getTargetAccountId())) {
            throw PaymentErrors.conflict("PAYMENT_BANK_CHANGE_STALE",
                    "The account changed after this request was made. Ask for the change again.");
        }
    }

    /** Checker says no. The account in use stays; the maker can ask again. */
    @Transactional
    public SupplierBankResponse reject(UUID supplierId, UUID changeId, String note) {
        UUID tenantId = TenantContext.requireTenantId();
        SupplierRef supplier = supplier(tenantId, supplierId);
        lock(tenantId, supplierId);
        SupplierBankChange change = waiting(tenantId, supplierId, changeId);
        UUID me = TenantContext.userId().orElse(null);
        if (change.getRequestedBy().equals(me)) {
            throw selfApproval("Someone else has to decide a change you asked for. You can withdraw it instead.");
        }
        String reason = note == null || note.isBlank() ? null
                : BankDetailsCheck.name(note, "PAYMENT_BANK_NOTE_INVALID", "Keep the reason under 200 characters.");
        close(change, SupplierBankChange.Status.REJECTED, reason, "Rejected", supplier);
        return current(tenantId, supplierId);
    }

    /** The maker takes the request back. */
    @Transactional
    public SupplierBankResponse withdraw(UUID supplierId, UUID changeId) {
        UUID tenantId = TenantContext.requireTenantId();
        SupplierRef supplier = supplier(tenantId, supplierId);
        lock(tenantId, supplierId);
        SupplierBankChange change = waiting(tenantId, supplierId, changeId);
        if (!change.getRequestedBy().equals(TenantContext.userId().orElse(null))) {
            throw PaymentErrors.forbidden("PAYMENT_BANK_NOT_YOURS", "Only the person who asked can withdraw it.");
        }
        close(change, SupplierBankChange.Status.WITHDRAWN, null, "Withdrew", supplier);
        return current(tenantId, supplierId);
    }

    private void close(SupplierBankChange change, SupplierBankChange.Status to, String note, String did,
            SupplierRef supplier) {
        change.decide(to, note, TenantContext.userId().orElse(null), clock.instant());
        changes.saveAndFlush(change);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BANK_ACCOUNT, change.getId(), did
                + " the bank change of supplier " + supplier.name() + ", ending " + change.getDetails().last4()));
    }

    private SupplierBankChange waiting(UUID tenantId, UUID supplierId, UUID changeId) {
        SupplierBankChange change = changes.findByTenantIdAndSupplierIdAndId(tenantId, supplierId, changeId)
                .orElseThrow(() -> PaymentErrors.notFound("PAYMENT_BANK_CHANGE_NOT_FOUND",
                        "This bank change doesn't exist."));
        if (!change.isPending()) {
            throw PaymentErrors.conflict("PAYMENT_BANK_CHANGE_CLOSED", "This change was already decided.");
        }
        return change;
    }

    private SupplierBankResponse current(UUID tenantId, UUID supplierId) {
        UUID me = TenantContext.userId().orElse(null);
        return new SupplierBankResponse(
                accounts.findPrimary(tenantId, supplierId).map(mapper::toResponse).orElse(null),
                accounts.findExtras(tenantId, supplierId).stream().map(mapper::toResponse).toList(),
                changes.findWaiting(tenantId, supplierId)
                        .map(c -> mapper.toResponse(c, c.getRequestedBy().equals(me))).orElse(null),
                settings.flag(APPROVAL_SETTING), settings.number(MAX_SETTING));
    }

    private SupplierBankAccount account(UUID tenantId, UUID supplierId, BankDetailsCheck.Checked in, boolean primary) {
        return new SupplierBankAccount(tenantId, supplierId, in.details(),
                id -> cipher.seal(tenantId, id, in.number()), in.upiId(), primary,
                TenantContext.userId().orElse(null), clock.instant());
    }

    private SupplierBankAccount account(UUID tenantId, UUID supplierId, UUID accountId) {
        return accounts.findByTenantIdAndSupplierIdAndId(tenantId, supplierId, accountId).orElseThrow(
                () -> PaymentErrors.notFound("PAYMENT_BANK_ACCOUNT_NOT_FOUND", "This bank account doesn't exist."));
    }

    private BankDetailsCheck.Checked checked(SupplierBankRequest r) {
        return check.check(new BankDetailsCheck.Typed(r.holderName(), r.ifsc(), r.bankName(), r.branchName(),
                r.accountNumber(), r.confirmAccountNumber(), r.upiId()));
    }

    private void lock(UUID tenantId, UUID supplierId) {
        accounts.lock("party_bank_account:" + tenantId + ":" + supplierId);
    }

    private SupplierRef supplier(UUID tenantId, UUID id) {
        return suppliers.find(tenantId, id).orElseThrow(PaymentErrors::supplierNotFound);
    }

    /** A merged supplier stays readable but its accounts can't be changed. */
    private SupplierRef changeable(UUID tenantId, UUID id) {
        SupplierRef supplier = supplier(tenantId, id);
        if (supplier.merged()) {
            throw MergedParty.refusal();
        }
        return supplier;
    }

    private static MarunthagamException selfApproval(String message) {
        return PaymentErrors.forbidden("PAYMENT_BANK_SELF_APPROVAL", message);
    }

    private static Map<String, Object> auditValues(SupplierBankAccount a) {
        Map<String, Object> values = BankDetailsCheck.auditValues(a.getDetails());
        values.put("upiId", a.getUpiId());
        values.put("primary", a.isPrimary());
        return values;
    }
}
