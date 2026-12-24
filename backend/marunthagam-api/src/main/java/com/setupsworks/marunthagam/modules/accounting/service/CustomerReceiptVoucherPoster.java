package com.setupsworks.marunthagam.modules.accounting.service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherStore;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherStore.Entry;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.payment.api.CustomerReceiptRecorded;
import com.setupsworks.marunthagam.modules.payment.api.CustomerReceiptReversed;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * The voucher of a customer receipt (ACC-01, ACC-04), in the recording transaction: Dr the cash or bank ledger the
 * mode settles to, Cr the customer's ledger. Reversing posts the mirror. A post-dated cheque is booked on the receipt date.
 */
@Service
class CustomerReceiptVoucherPoster {

    static final String SOURCE = "CUSTOMER_RECEIPT";
    static final String PAID = "RECEIPT";
    static final String REVERSAL = "RECEIPT_REVERSAL";

    private final VoucherStore store;
    private final AuditRecorder audit;
    private final Clock clock;

    CustomerReceiptVoucherPoster(VoucherStore store, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.audit = audit;
        this.clock = clock;
    }

    @EventListener
    void onRecorded(CustomerReceiptRecorded e) {
        if (store.exists(e.tenantId(), SOURCE, e.receiptId(), PAID)) {
            return;
        }
        UUID userId = TenantContext.userId().orElse(null);
        var now = clock.instant();
        String settles = store.modeLedger(e.tenantId(), e.modeCode());
        UUID money = settles == null ? null : store.systemLedger(e.tenantId(), settles, userId, now);
        if (money == null) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "ACCOUNTING_LEDGER_MISSING",
                    "The books don't know which cash or bank ledger this payment mode uses. Ask the owner to check it.");
        }
        // The same ledger code as the customer's sales use.
        String id = e.customerId().toString().replace("-", "");
        String name = e.customerName().length() > 120 ? e.customerName().substring(0, 120) : e.customerName();
        UUID party = store.partyLedger(e.tenantId(), e.customerId(), "CUS-" + id.substring(20), name, "ASSET", userId, now);
        post(e.tenantId(), e.branchId(), PAID, e.receiptDate(), e.receiptId(), "Receipt " + e.docNo(),
                List.of(new Entry(money, "DR", e.amount()), new Entry(party, "CR", e.amount())), userId, now);
    }

    @EventListener
    void onReversed(CustomerReceiptReversed e) {
        if (store.exists(e.tenantId(), SOURCE, e.receiptId(), REVERSAL)) {
            return;
        }
        var original = store.find(e.tenantId(), SOURCE, e.receiptId(), PAID);
        if (original.isEmpty()) {
            return; // recorded before the books existed: nothing to mirror
        }
        List<Entry> flipped = store.entries(e.tenantId(), original.get().id()).stream()
                .map(x -> new Entry(x.ledgerId(), "DR".equals(x.side()) ? "CR" : "DR", x.amount())).toList();
        post(e.tenantId(), e.branchId(), REVERSAL, e.on(), e.receiptId(), "Reversal of receipt " + e.docNo(), flipped,
                TenantContext.userId().orElse(null), clock.instant());
    }

    private void post(UUID tenantId, UUID branchId, String type, java.time.LocalDate date, UUID receiptId,
            String narration, List<Entry> entries, UUID userId, java.time.Instant now) {
        UUID id = store.insert(tenantId, branchId, type, date, SOURCE, receiptId, narration, entries, userId, now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, id, narration)
                .after(Map.of("type", type, "lines", entries.size())));
    }
}
