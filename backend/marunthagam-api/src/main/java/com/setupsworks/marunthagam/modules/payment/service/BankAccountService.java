package com.setupsworks.marunthagam.modules.payment.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.payment.domain.BankAccountCipher;
import com.setupsworks.marunthagam.modules.payment.repository.BankAccountStore;
import com.setupsworks.marunthagam.modules.platform.api.ReferenceLookup;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The business's own bank accounts (ADM-02, payment settings). Read needs {@code payment.bank.view}, change needs
 * {@code payment.bank.manage}. The account number (9 to 18 digits, typed twice) is encrypted before it is stored and
 * is never returned, logged or audited: only its last four digits. The number and IFSC cannot be changed: add the new
 * account and switch the old one off. A known IFSC fills the bank and branch from the directory; for an unknown one
 * (or before the directory is loaded) the person types them. Audited; edits are optimistic (If-Match = version).
 */
@Service
public class BankAccountService {

    public static final String VIEW = "payment.bank.view";
    public static final String MANAGE = "payment.bank.manage";

    private static final Pattern IFSC = Pattern.compile("^[A-Z]{4}0[A-Z0-9]{6}$");
    private static final Pattern NUMBER = Pattern.compile("^[0-9]{9,18}$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final int NAME_MAX = 200;

    private final BankAccountStore store;
    private final BankAccountCipher cipher;
    private final ReferenceLookup reference;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ApprovalGate approvals;

    BankAccountService(BankAccountStore store, BankAccountCipher cipher, ReferenceLookup reference,
            PermissionChecker permissions, AuditRecorder audit, Clock clock, ApprovalGate approvals) {
        this.approvals = approvals;
        this.store = store;
        this.cipher = cipher;
        this.reference = reference;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record BankAccount(UUID id, String holderName, String ifsc, String bankName, String branchName,
            String accountLast4, boolean active, Instant updatedAt, long version) {
    }

    public record BankAccountPage(List<BankAccount> items, int page, int size, long totalItems, int totalPages) {
    }

    /** What the person typed. {@code toString} never shows the account number. */
    public record NewAccount(String holderName, String ifsc, String bankName, String branchName, String accountNumber,
            String confirmAccountNumber) {
        @Override
        public String toString() {
            return "NewAccount[ifsc=" + ifsc + "]";
        }
    }

    @Transactional(readOnly = true)
    public BankAccountPage list(int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        long total = store.count(tenantId);
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) page * size;
        List<BankAccount> rows = offset >= total ? List.of()
                : store.page(tenantId, offset, size).stream().map(BankAccountService::view).toList();
        return new BankAccountPage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional
    public BankAccount create(NewAccount in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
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

        UUID id = Uuids.v7();
        String last4 = number.substring(number.length() - 4);
        // Fails closed (no key configured) before anything is read or written.
        BankAccountCipher.Sealed sealed = cipher.seal(tenantId, id, number);
        store.lockForAdd(tenantId);
        boolean taken = store.candidates(tenantId, ifsc, last4).stream()
                .anyMatch(c -> cipher.open(tenantId, c.id(), c.sealed()).equals(number));
        if (taken) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PAYMENT_BANK_ACCOUNT_TAKEN",
                    "This account is already in the list.");
        }
        // The approval keeps a keyed fingerprint, never the number; approved for one number, it can't be used for another.
        approvals.requireSecondPerson("SETTING_BANK", "ADD|" + cipher.fingerprint(tenantId, String.join("|", number, ifsc, bank, branch, holder)),
                "Add bank account ending " + last4 + " at " + ifsc + ", holder " + holder);
        Instant now = clock.instant();
        store.insert(tenantId, new BankAccountStore.Row(id, holder, ifsc, bank, branch, last4, true, now, 0), sealed,
                TenantContext.userId().orElse(null), now);
        BankAccountStore.Row saved = store.find(tenantId, id, false).orElseThrow(BankAccountService::notFound);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BANK_ACCOUNT, id,
                "Added bank account ending " + last4).after(auditValues(saved)));
        return view(saved);
    }

    /** The holder's name and whether it is in use; the number and IFSC never change. */
    @Transactional
    public BankAccount update(UUID id, String holderName, boolean active, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        BankAccountStore.Row current = store.find(tenantId, id, true).orElseThrow(BankAccountService::notFound);
        if (current.version() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        String holder = name(holderName, "PAYMENT_BANK_HOLDER_INVALID", "Enter the account holder's name.");
        if (holder.equals(current.holderName()) && active == current.active()) {
            return view(current); // nothing changed: no new version, no audit entry
        }
        approvals.requireSecondPerson("SETTING_BANK", "EDIT|" + id + "|" + version + "|" + active + "|" + holder,
                "Bank account ending " + current.last4() + ": holder " + holder + (active ? ", in use" : ", not in use"));
        store.update(tenantId, id, holder, active, TenantContext.userId().orElse(null), clock.instant());
        BankAccountStore.Row saved = store.find(tenantId, id, false).orElseThrow(BankAccountService::notFound);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BANK_ACCOUNT, id,
                "Changed bank account ending " + saved.last4()).before(auditValues(current)).after(auditValues(saved)));
        return view(saved);
    }

    private static String name(String raw, String code, String message) {
        String s = raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
        if (s.isEmpty() || s.length() > NAME_MAX || CONTROL.matcher(s).find()) {
            throw bad(code, message);
        }
        return s;
    }

    private static Map<String, Object> auditValues(BankAccountStore.Row r) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("holderName", r.holderName());
        values.put("ifsc", r.ifsc());
        values.put("bankName", r.bankName());
        values.put("branchName", r.branchName());
        values.put("accountLast4", r.last4());
        values.put("active", r.active());
        return values;
    }

    private static BankAccount view(BankAccountStore.Row r) {
        return new BankAccount(r.id(), r.holderName(), r.ifsc(), r.bankName(), r.branchName(), r.last4(), r.active(),
                r.updatedAt(), r.version());
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "PAYMENT_BANK_NOT_FOUND", "This bank account doesn't exist.");
    }

    private static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }
}
