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

    private static final Pattern IFSC = Pattern.compile("^[A-Z]{4}0[A-Z0-9]{6}$");
    private static final Pattern NUMBER = Pattern.compile("^[0-9]{9,18}$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");
    private static final int NAME_MAX = 200;

    private final SupplierBankStore store;
    private final SupplierLookup suppliers;
    private final BankAccountCipher cipher;
    private final ReferenceLookup reference;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    SupplierBankService(SupplierBankStore store, SupplierLookup suppliers, BankAccountCipher cipher,
            ReferenceLookup reference, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.suppliers = suppliers;
        this.cipher = cipher;
        this.reference = reference;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record SupplierBankAccount(String holderName, String ifsc, String bankName, String branchName,
            String accountLast4, Instant updatedAt, long version) {
    }

    /** {@code account} is null while the supplier has none. */
    public record SupplierBank(SupplierBankAccount account) {
    }

    @Transactional(readOnly = true)
    public SupplierBank get(UUID supplierId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        supplier(tenantId, supplierId);
        return new SupplierBank(store.find(tenantId, supplierId).map(SupplierBankService::view).orElse(null));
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
        return new SupplierBank(view(saved));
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
