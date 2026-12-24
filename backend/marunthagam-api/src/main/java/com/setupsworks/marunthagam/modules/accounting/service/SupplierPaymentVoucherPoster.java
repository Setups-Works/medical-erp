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
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.payment.api.SupplierPaymentRecorded;
import com.setupsworks.marunthagam.modules.payment.api.SupplierPaymentReversed;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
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

    private final VoucherStore store;
    private final SupplierLookup suppliers;
    private final AuditRecorder audit;
    private final Clock clock;

    SupplierPaymentVoucherPoster(VoucherStore store, SupplierLookup suppliers, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.suppliers = suppliers;
        this.audit = audit;
        this.clock = clock;
    }

    @EventListener
    void onRecorded(SupplierPaymentRecorded e) {
        if (store.exists(e.tenantId(), SOURCE, e.paymentId(), PAID)) {
            return;
        }
        UUID userId = TenantContext.userId().orElse(null);
        var now = clock.instant();
        var supplier = suppliers.find(e.tenantId(), e.supplierId()).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
        String settles = store.modeLedger(e.tenantId(), e.modeCode());
        UUID money = settles == null ? null : store.systemLedger(e.tenantId(), settles, userId, now);
        if (money == null) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "ACCOUNTING_LEDGER_MISSING",
                    "The books don't know which cash or bank ledger this payment mode uses. Ask the owner to check it.");
        }
        UUID party = store.partyLedger(e.tenantId(), supplier.id(), PurchaseVoucherPoster.supplierCode(supplier),
                supplier.name(), userId, now);
        post(e.tenantId(), e.branchId(), PAID, e.paymentDate(), e.paymentId(), "Payment " + e.docNo(),
                List.of(new Entry(party, "DR", e.amount()), new Entry(money, "CR", e.amount())), userId, now);
    }

    @EventListener
    void onReversed(SupplierPaymentReversed e) {
        if (store.exists(e.tenantId(), SOURCE, e.paymentId(), REVERSAL)) {
            return;
        }
        var original = store.find(e.tenantId(), SOURCE, e.paymentId(), PAID);
        if (original.isEmpty()) {
            return; // recorded before the books existed: nothing to mirror
        }
        List<Entry> flipped = store.entries(e.tenantId(), original.get().id()).stream()
                .map(x -> new Entry(x.ledgerId(), "DR".equals(x.side()) ? "CR" : "DR", x.amount())).toList();
        post(e.tenantId(), e.branchId(), REVERSAL, e.on(), e.paymentId(), "Reversal of payment " + e.docNo(), flipped,
                TenantContext.userId().orElse(null), clock.instant());
    }

    private void post(UUID tenantId, UUID branchId, String type, java.time.LocalDate date, UUID paymentId,
            String narration, List<Entry> entries, UUID userId, java.time.Instant now) {
        UUID id = store.insert(tenantId, branchId, type, date, SOURCE, paymentId, narration, entries, userId, now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, id, narration)
                .after(Map.of("type", type, "lines", entries.size())));
    }
}
