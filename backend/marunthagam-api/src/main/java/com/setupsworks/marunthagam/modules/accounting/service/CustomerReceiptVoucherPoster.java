package com.setupsworks.marunthagam.modules.accounting.service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.service.VoucherBook.Entry;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.payment.api.CustomerReceiptRecorded;
import com.setupsworks.marunthagam.modules.payment.api.CustomerReceiptReversed;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.event.EventListener;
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

    private final VoucherBook vouchers;
    private final AuditRecorder audit;
    private final Clock clock;

    CustomerReceiptVoucherPoster(VoucherBook vouchers, AuditRecorder audit, Clock clock) {
        this.vouchers = vouchers;
        this.audit = audit;
        this.clock = clock;
    }

    @EventListener
    void onRecorded(CustomerReceiptRecorded e) {
        if (vouchers.exists(e.tenantId(), SOURCE, e.receiptId(), PAID)) {
            return;
        }
        UUID userId = TenantContext.userId().orElse(null);
        var now = clock.instant();
        String settles = vouchers.modeLedger(e.tenantId(), e.modeCode());
        UUID money = settles == null ? null : vouchers.systemLedger(e.tenantId(), settles, userId, now);
        if (money == null) {
            throw AccountingErrors.modeLedgerMissing();
        }
        UUID party = vouchers.customerLedger(e.tenantId(), e.customerId(), e.customerName(), userId, now);
        post(e.tenantId(), e.branchId(), PAID, e.receiptDate(), e.receiptId(), "Receipt " + e.docNo(),
                List.of(new Entry(money, "DR", e.amount()), new Entry(party, "CR", e.amount())), userId, now);
    }

    @EventListener
    void onReversed(CustomerReceiptReversed e) {
        if (vouchers.exists(e.tenantId(), SOURCE, e.receiptId(), REVERSAL)) {
            return;
        }
        var mirror = vouchers.mirror(e.tenantId(), SOURCE, e.receiptId(), PAID);
        if (mirror.isEmpty()) {
            return; // recorded before the books existed: nothing to mirror
        }
        post(e.tenantId(), e.branchId(), REVERSAL, e.on(), e.receiptId(), "Reversal of receipt " + e.docNo(), mirror.get(),
                TenantContext.userId().orElse(null), clock.instant());
    }

    private void post(UUID tenantId, UUID branchId, String type, java.time.LocalDate date, UUID receiptId,
            String narration, List<Entry> entries, UUID userId, java.time.Instant now) {
        UUID id = vouchers.insert(tenantId, branchId, type, date, SOURCE, receiptId, narration, entries, userId, now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, id, narration)
                .after(Map.of("type", type, "lines", entries.size())));
    }
}
