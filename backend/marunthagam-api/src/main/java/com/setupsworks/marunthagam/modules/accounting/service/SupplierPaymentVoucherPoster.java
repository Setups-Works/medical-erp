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
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.payment.api.SupplierPaymentRecorded;
import com.setupsworks.marunthagam.modules.payment.api.SupplierPaymentReversed;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * The voucher of a payment to a supplier (ACC-02, ACC-04), in the recording transaction: Dr the supplier's ledger, Cr the
 * cash or bank ledger the payment mode settles to ({@code payment_mode.ledger_system_code}). Reversing the payment posts
 * the mirror. Builder's choice, a CA to confirm: a post-dated cheque is booked on the payment date, not when it clears.
 */
@Service
class SupplierPaymentVoucherPoster {

    static final String SOURCE = "SUPPLIER_PAYMENT";
    static final String PAID = "PAYMENT";
    static final String REVERSAL = "PAYMENT_REVERSAL";

    private final VoucherBook vouchers;
    private final SupplierLookup suppliers;
    private final AuditRecorder audit;
    private final Clock clock;

    SupplierPaymentVoucherPoster(VoucherBook vouchers, SupplierLookup suppliers, AuditRecorder audit, Clock clock) {
        this.vouchers = vouchers;
        this.suppliers = suppliers;
        this.audit = audit;
        this.clock = clock;
    }

    @EventListener
    void onRecorded(SupplierPaymentRecorded e) {
        if (vouchers.exists(e.tenantId(), SOURCE, e.paymentId(), PAID)) {
            return;
        }
        UUID userId = TenantContext.userId().orElse(null);
        var now = clock.instant();
        var supplier = suppliers.find(e.tenantId(), e.supplierId()).orElseThrow(AccountingErrors::supplierNotFound);
        String settles = vouchers.modeLedger(e.tenantId(), e.modeCode());
        UUID money = settles == null ? null : vouchers.systemLedger(e.tenantId(), settles, userId, now);
        if (money == null) {
            throw AccountingErrors.modeLedgerMissing();
        }
        UUID party = vouchers.supplierLedger(e.tenantId(), supplier.id(), PurchaseVoucherPoster.supplierCode(supplier),
                supplier.name(), userId, now);
        post(e.tenantId(), e.branchId(), PAID, e.paymentDate(), e.paymentId(), "Payment " + e.docNo(),
                List.of(new Entry(party, "DR", e.amount()), new Entry(money, "CR", e.amount())), userId, now);
    }

    @EventListener
    void onReversed(SupplierPaymentReversed e) {
        if (vouchers.exists(e.tenantId(), SOURCE, e.paymentId(), REVERSAL)) {
            return;
        }
        var mirror = vouchers.mirror(e.tenantId(), SOURCE, e.paymentId(), PAID);
        if (mirror.isEmpty()) {
            return; // recorded before the books existed: nothing to mirror
        }
        post(e.tenantId(), e.branchId(), REVERSAL, e.on(), e.paymentId(), "Reversal of payment " + e.docNo(), mirror.get(),
                TenantContext.userId().orElse(null), clock.instant());
    }

    private void post(UUID tenantId, UUID branchId, String type, java.time.LocalDate date, UUID paymentId,
            String narration, List<Entry> entries, UUID userId, java.time.Instant now) {
        UUID id = vouchers.insert(tenantId, branchId, type, date, SOURCE, paymentId, narration, entries, userId, now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, id, narration)
                .after(Map.of("type", type, "lines", entries.size())));
    }
}
