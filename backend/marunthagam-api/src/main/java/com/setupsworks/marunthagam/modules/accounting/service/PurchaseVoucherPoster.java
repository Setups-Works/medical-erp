package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.time.Clock;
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
import com.setupsworks.marunthagam.modules.purchase.api.PurchasePosted;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseReversed;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Writes the voucher for a posted purchase invoice and its mirror when it is reversed (PUR-07, ACC-04), in the same
 * transaction as the posting (a plain synchronous listener). Dr Purchase (taxable), Dr Freight Inward (freight and
 * other charges), Dr Input CGST / SGST / IGST, Dr or Cr Round Off; Cr the supplier's ledger for the invoice total.
 * Replaying an event is harmless: one voucher of a kind per source document. Builder's choices, a CA to confirm
 * (CHART_OF_ACCOUNTS.md): input tax is booked to the input ledgers, or to purchases when the company takes no credit, and charges go to one ledger.
 */
@Service
class PurchaseVoucherPoster {

    static final String SOURCE = "PURCHASE_INVOICE";
    static final String POSTED = "PURCHASE";
    static final String REVERSAL = "PURCHASE_REVERSAL";
    private static final String EVENT = "PURCHASE";

    private final VoucherStore store;
    private final SupplierLookup suppliers;
    private final AuditRecorder audit;
    private final Clock clock;
    private final PostingRuleService rules;

    PurchaseVoucherPoster(VoucherStore store, SupplierLookup suppliers, AuditRecorder audit, Clock clock, PostingRuleService rules) {
        this.rules = rules;
        this.store = store;
        this.suppliers = suppliers;
        this.audit = audit;
        this.clock = clock;
    }

    @EventListener
    void onPosted(PurchasePosted e) {
        if (store.exists(e.tenantId(), SOURCE, e.invoiceId(), POSTED)) {
            return;
        }
        UUID userId = TenantContext.userId().orElse(null);
        var now = clock.instant();
        var supplier = suppliers.find(e.tenantId(), e.supplierId()).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
        List<Entry> entries = new ArrayList<>();
        add(entries, store.systemLedger(e.tenantId(), rules.code(e.tenantId(), EVENT, "PURCHASE", e.docDate()), userId, now), "DR",
                e.inputCredit() ? e.taxable() : e.taxable().add(e.cgst()).add(e.sgst()).add(e.igst()));
        if (e.inputCredit()) {
        add(entries, store.systemLedger(e.tenantId(), rules.code(e.tenantId(), EVENT, "FREIGHT_INWARD", e.docDate()), userId, now), "DR", e.charges());
            add(entries, store.systemLedger(e.tenantId(), rules.code(e.tenantId(), EVENT, "INPUT_CGST", e.docDate()), userId, now), "DR", e.cgst());
            add(entries, store.systemLedger(e.tenantId(), rules.code(e.tenantId(), EVENT, "INPUT_SGST", e.docDate()), userId, now), "DR", e.sgst());
            add(entries, store.systemLedger(e.tenantId(), rules.code(e.tenantId(), EVENT, "INPUT_IGST", e.docDate()), userId, now), "DR", e.igst());
        }
        UUID roundOff = store.systemLedger(e.tenantId(), rules.code(e.tenantId(), EVENT, "ROUND_OFF", e.docDate()), userId, now);
        add(entries, roundOff, e.roundOff().signum() >= 0 ? "DR" : "CR", e.roundOff().abs());
        UUID party = store.partyLedger(e.tenantId(), supplier.id(), supplierCode(supplier), supplier.name(), userId, now);
        add(entries, party, "CR", e.grandTotal());
        post(e.tenantId(), e.branchId(), POSTED, e.docDate(), e.invoiceId(), "Purchase " + e.docNo(), entries, userId,
                now);
    }

    @EventListener
    void onReversed(PurchaseReversed e) {
        if (store.exists(e.tenantId(), SOURCE, e.invoiceId(), REVERSAL)) {
            return;
        }
        var original = store.find(e.tenantId(), SOURCE, e.invoiceId(), POSTED);
        if (original.isEmpty()) {
            return; // posted before the books existed: nothing to mirror
        }
        List<Entry> flipped = store.entries(e.tenantId(), original.get().id()).stream()
                .map(x -> new Entry(x.ledgerId(), "DR".equals(x.side()) ? "CR" : "DR", x.amount())).toList();
        post(e.tenantId(), e.branchId(), REVERSAL, e.on(), e.invoiceId(), "Reversal of purchase " + e.docNo(), flipped,
                TenantContext.userId().orElse(null), clock.instant());
    }

    /** The ledger code of a supplier: their own code, or the start of their id when they have none. */
    static String supplierCode(SupplierLookup.SupplierRef s) {
        String own = s.code() == null ? "" : s.code().replaceAll("[^A-Za-z0-9._/-]", "");
        return "SUP-" + (own.isEmpty() ? s.id().toString().substring(0, 8) : own);
    }

    private void post(UUID tenantId, UUID branchId, String type, java.time.LocalDate date, UUID invoiceId,
            String narration, List<Entry> entries, UUID userId, java.time.Instant now) {
        UUID id = store.insert(tenantId, branchId, type, date, SOURCE, invoiceId, narration, entries, userId, now);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, id, narration)
                .after(Map.of("type", type, "lines", entries.size())));
    }

    private static void add(List<Entry> entries, UUID ledger, String side, BigDecimal amount) {
        if (amount != null && amount.signum() > 0) {
            if (ledger == null) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "ACCOUNTING_LEDGER_MISSING",
                        "A ledger the books need is missing. Ask the owner to check the chart of accounts.");
            }
            entries.add(new Entry(ledger, side, amount));
        }
    }
}
