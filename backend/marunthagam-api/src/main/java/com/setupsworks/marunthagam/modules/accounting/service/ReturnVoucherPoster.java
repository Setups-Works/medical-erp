package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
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
import com.setupsworks.marunthagam.modules.returns.api.ReturnNoteEvents.CreditNoteCancelled;
import com.setupsworks.marunthagam.modules.returns.api.ReturnNoteEvents.CreditNotePosted;
import com.setupsworks.marunthagam.modules.returns.api.ReturnNoteEvents.DebitNoteCancelled;
import com.setupsworks.marunthagam.modules.returns.api.ReturnNoteEvents.DebitNotePosted;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * ACC-04 for returns: a posted sales credit note is one voucher (Dr Sales Return and the output tax ledgers, Cr the customer's ledger, Cr cash when it is
 * refunded, or Cr the vouchers outstanding when it is exchanged), a posted purchase debit note the mirror for the supplier (Dr the supplier, Cr Purchase Return and the input tax ledgers). The ledgers come from the
 * posting rules (events SALES_RETURN and PURCHASE_RETURN) on the note's date. A cancelled note posts the mirror voucher; one voucher of a kind per document.
 */
@Service
class ReturnVoucherPoster {

    private static final String CREDIT = "CREDIT_NOTE";
    private static final String DEBIT = "DEBIT_NOTE";
    private static final String SALES_RETURN = "SALES_RETURN";
    private static final String PURCHASE_RETURN = "PURCHASE_RETURN";
    private static final String REVERSAL = "_REVERSAL";

    private final VoucherStore store;
    private final SupplierLookup suppliers;
    private final PostingRuleService rules;
    private final AuditRecorder audit;
    private final Clock clock;

    ReturnVoucherPoster(VoucherStore store, SupplierLookup suppliers, PostingRuleService rules, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.suppliers = suppliers;
        this.rules = rules;
        this.audit = audit;
        this.clock = clock;
    }

    @EventListener
    void onCreditNote(CreditNotePosted e) {
        if (store.exists(e.tenantId(), CREDIT, e.noteId(), SALES_RETURN)) {
            return;
        }
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        List<Entry> entries = new ArrayList<>();
        // A rate-difference note is not a return: its taxable value goes to the discount ledger of its own rules (ACC-15).
        String event = e.rateDifference() ? "SALES_RATE_NOTE" : SALES_RETURN;
        ledger(entries, e.tenantId(), event, e.rateDifference() ? "DISCOUNT" : "SALES_RETURN", e.date(), "DR", e.taxable(), userId, now);
        ledger(entries, e.tenantId(), event, "OUTPUT_CGST", e.date(), "DR", e.cgst(), userId, now);
        ledger(entries, e.tenantId(), event, "OUTPUT_SGST", e.date(), "DR", e.sgst(), userId, now);
        ledger(entries, e.tenantId(), event, "OUTPUT_IGST", e.date(), "DR", e.igst(), userId, now);
        if (!e.rateDifference()) {
            ledger(entries, e.tenantId(), event, "OUTPUT_CESS", e.date(), "DR", e.cess(), userId, now);
            ledger(entries, e.tenantId(), event, "ROUND_OFF", e.date(), e.roundOff().signum() >= 0 ? "DR" : "CR", e.roundOff().abs(), userId, now);
        }
        UUID counter;
        if ("REFUND".equals(e.settleMode())) {
            counter = store.systemLedger(e.tenantId(), rules.code(e.tenantId(), "SALE", "CASH", e.date()), userId, now);
        } else if ("EXCHANGE".equals(e.settleMode())) {
            // Owed to whoever holds the code, like a gift voucher: the bill that uses it takes it off the same ledger.
            counter = store.systemLedger(e.tenantId(), rules.code(e.tenantId(), "GIFT_VOUCHER", "OUTSTANDING", e.date()), userId, now);
        } else {
            String id = e.customerId().toString().replace("-", "");
            String name = e.customerName() == null ? "Customer " + id.substring(20) : e.customerName();
            counter = store.partyLedger(e.tenantId(), e.customerId(), "CUS-" + id.substring(20), name.length() > 120 ? name.substring(0, 120) : name, "ASSET", userId, now);
        }
        entries.add(new Entry(counter, "CR", e.grandTotal()));
        post(e.tenantId(), e.branchId(), SALES_RETURN, e.date(), CREDIT, e.noteId(), "Credit note " + e.docNo(), entries, userId, now);
    }

    @EventListener
    void onCreditNoteCancelled(CreditNoteCancelled e) {
        mirror(e.tenantId(), e.branchId(), CREDIT, SALES_RETURN, e.noteId(), e.on(), "Reversal of credit note " + e.docNo());
    }

    @EventListener
    void onDebitNote(DebitNotePosted e) {
        if (store.exists(e.tenantId(), DEBIT, e.noteId(), PURCHASE_RETURN)) {
            return;
        }
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        var supplier = suppliers.find(e.tenantId(), e.supplierId()).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
        List<Entry> entries = new ArrayList<>();
        entries.add(new Entry(store.partyLedger(e.tenantId(), supplier.id(), PurchaseVoucherPoster.supplierCode(supplier), supplier.name(), userId, now), "DR", e.grandTotal()));
        String event = e.rateDifference() ? "PURCHASE_RATE_NOTE" : PURCHASE_RETURN;
        ledger(entries, e.tenantId(), event, e.rateDifference() ? "DISCOUNT" : "PURCHASE_RETURN", e.date(), "CR",
                e.inputCredit() ? e.taxable() : e.taxable().add(e.cgst()).add(e.sgst()).add(e.igst()), userId, now);
        if (e.inputCredit()) {
            ledger(entries, e.tenantId(), event, "INPUT_CGST", e.date(), "CR", e.cgst(), userId, now);
            ledger(entries, e.tenantId(), event, "INPUT_SGST", e.date(), "CR", e.sgst(), userId, now);
            ledger(entries, e.tenantId(), event, "INPUT_IGST", e.date(), "CR", e.igst(), userId, now);
        }
        if (!e.rateDifference()) {
            ledger(entries, e.tenantId(), event, "ROUND_OFF", e.date(), e.roundOff().signum() >= 0 ? "CR" : "DR", e.roundOff().abs(), userId, now);
        }
        post(e.tenantId(), e.branchId(), PURCHASE_RETURN, e.date(), DEBIT, e.noteId(), "Debit note " + e.docNo(), entries, userId, now);
    }

    @EventListener
    void onDebitNoteCancelled(DebitNoteCancelled e) {
        mirror(e.tenantId(), e.branchId(), DEBIT, PURCHASE_RETURN, e.noteId(), e.on(), "Reversal of debit note " + e.docNo());
    }

    private void mirror(UUID tenantId, UUID branchId, String source, String type, UUID noteId, LocalDate on, String narration) {
        if (store.exists(tenantId, source, noteId, type + REVERSAL)) {
            return;
        }
        var original = store.find(tenantId, source, noteId, type);
        if (original.isEmpty()) {
            return; // posted before the books existed: nothing to mirror
        }
        List<Entry> flipped = store.entries(tenantId, original.get().id()).stream().map(x -> new Entry(x.ledgerId(), "DR".equals(x.side()) ? "CR" : "DR", x.amount())).toList();
        post(tenantId, branchId, type + REVERSAL, on, source, noteId, narration, flipped, TenantContext.userId().orElse(null), clock.instant());
    }

    private void ledger(List<Entry> entries, UUID tenantId, String event, String role, LocalDate on, String side, BigDecimal amount, UUID userId, Instant now) {
        if (amount != null && amount.signum() > 0) {
            entries.add(new Entry(store.systemLedger(tenantId, rules.code(tenantId, event, role, on), userId, now), side, amount));
        }
    }

    private void post(UUID tenantId, UUID branchId, String type, LocalDate date, String source, UUID id, String narration, List<Entry> entries, UUID userId, Instant now) {
        UUID voucher = store.insert(tenantId, branchId, type, date, source, id, narration, entries, userId, now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, voucher, narration).after(Map.of("type", type, "lines", entries.size())));
    }
}
