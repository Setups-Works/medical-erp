package com.setupsworks.marunthagam.modules.payment.service;

import java.time.Clock;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.payment.domain.BankAccount;
import com.setupsworks.marunthagam.modules.payment.domain.BankAccountCipher;
import com.setupsworks.marunthagam.modules.payment.domain.BankDetails;
import com.setupsworks.marunthagam.modules.payment.dto.request.BankAccountUpdateRequest;
import com.setupsworks.marunthagam.modules.payment.dto.request.NewBankAccountRequest;
import com.setupsworks.marunthagam.modules.payment.dto.response.BankAccountPageResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.BankAccountResponse;
import com.setupsworks.marunthagam.modules.payment.mapper.BankAccountMapper;
import com.setupsworks.marunthagam.modules.payment.repository.BankAccountRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The business's own bank accounts (ADM-02, payment settings). The account number (9 to 18 digits, typed twice) is
 * encrypted before it is stored and is never returned, logged or audited: only its last four digits. The number and IFSC
 * cannot be changed: add the new account and switch the old one off. Audited; edits are optimistic (If-Match = version).
 */
@Service
public class BankAccountService {

    private final BankAccountRepository accounts;
    private final BankAccountMapper mapper;
    private final BankAccountCipher cipher;
    private final BankDetailsCheck check;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ApprovalGate approvals;

    BankAccountService(BankAccountRepository accounts, BankAccountMapper mapper, BankAccountCipher cipher,
            BankDetailsCheck check, AuditRecorder audit, Clock clock, ApprovalGate approvals) {
        this.accounts = accounts;
        this.mapper = mapper;
        this.cipher = cipher;
        this.check = check;
        this.audit = audit;
        this.clock = clock;
        this.approvals = approvals;
    }

    @Transactional(readOnly = true)
    public BankAccountPageResponse list(int page, int size) {
        Page<BankAccount> found = accounts.findPage(TenantContext.requireTenantId(), Paging.at(page, size));
        return new BankAccountPageResponse(found.map(mapper::toResponse).getContent(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    @Transactional
    public BankAccountResponse create(NewBankAccountRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        BankDetailsCheck.Checked in = check.check(new BankDetailsCheck.Typed(r.holderName(), r.ifsc(), r.bankName(),
                r.branchName(), r.accountNumber(), r.confirmAccountNumber(), null));
        BankDetails d = in.details();
        String number = in.number();
        // Fails closed (no key configured) before anything is read or written.
        BankAccount account = new BankAccount(tenantId, d, id -> cipher.seal(tenantId, id, number),
                TenantContext.userId().orElse(null), clock.instant());
        accounts.lockForAdd("bank_account:" + tenantId);
        boolean taken = accounts.findAlike(tenantId, d.ifsc(), d.last4()).stream()
                .anyMatch(a -> cipher.open(tenantId, a.getId(), a.getNumber()).equals(number));
        if (taken) {
            throw PaymentErrors.conflict("PAYMENT_BANK_ACCOUNT_TAKEN", "This account is already in the list.");
        }
        // The approval keeps a keyed fingerprint, never the number; approved for one number, it can't be used for another.
        approvals.requireSecondPerson("SETTING_BANK",
                "ADD|" + cipher.fingerprint(tenantId,
                        String.join("|", number, d.ifsc(), d.bankName(), d.branchName(), d.holderName())),
                "Add bank account ending " + d.last4() + " at " + d.ifsc() + ", holder " + d.holderName());
        accounts.saveAndFlush(account);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BANK_ACCOUNT, account.getId(),
                "Added bank account ending " + d.last4()).after(auditValues(account)));
        return mapper.toResponse(account);
    }

    /** The holder's name and whether it is in use; the number and IFSC never change. */
    @Transactional
    public BankAccountResponse update(UUID id, BankAccountUpdateRequest r, long version) {
        BankAccount account = accounts.findForUpdate(TenantContext.requireTenantId(), id).orElseThrow(
                () -> PaymentErrors.notFound("PAYMENT_BANK_NOT_FOUND", "This bank account doesn't exist."));
        if (account.getVersion() != version) {
            throw PaymentErrors.stale();
        }
        String holder = BankDetailsCheck.holder(r.holderName());
        boolean active = r.active();
        if (holder.equals(account.getDetails().holderName()) && active == account.isActive()) {
            return mapper.toResponse(account); // nothing changed: no new version, no audit entry
        }
        String last4 = account.getDetails().last4();
        approvals.requireSecondPerson("SETTING_BANK", "EDIT|" + id + "|" + version + "|" + active + "|" + holder,
                "Bank account ending " + last4 + ": holder " + holder + (active ? ", in use" : ", not in use"));
        Map<String, Object> before = auditValues(account);
        account.change(holder, active, TenantContext.userId().orElse(null), clock.instant());
        accounts.saveAndFlush(account);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.BANK_ACCOUNT, id,
                "Changed bank account ending " + last4).before(before).after(auditValues(account)));
        return mapper.toResponse(account);
    }

    private static Map<String, Object> auditValues(BankAccount a) {
        Map<String, Object> values = BankDetailsCheck.auditValues(a.getDetails());
        values.put("active", a.isActive());
        return values;
    }
}
