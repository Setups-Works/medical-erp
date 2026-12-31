package com.setupsworks.marunthagam.modules.reporting.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.party.api.SupplierTerms;
import com.setupsworks.marunthagam.modules.payment.api.SupplierPaymentLedgerSource;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseLedgerSource;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths.Doc;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths.DocType;
import com.setupsworks.marunthagam.common.money.SupplierLedgerMaths.PaymentFact;
import com.setupsworks.marunthagam.modules.returns.api.DebitNoteLedgerSource;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * What the supplier pages (ledger, outstanding) both start from: the supplier (404 for an unknown id, a customer or
 * another tenant's), its credit terms and every POSTED purchase invoice, debit note and every payment that counts
 * (not reversed), oldest first. Read-only, no
 * permission check (the calling service does that first), tenant always passed in from the token.
 */
@Component
class SupplierBooks {

    /** Business day = India (no per-tenant time zone setting yet), as the other "today" rules. */
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    /** {@code docs} holds the bills, debit notes and payments; {@code payments} says what each payment was allocated to. */
    record Books(SupplierRef supplier, SupplierTerms.Terms terms, List<Doc> docs, List<PaymentFact> payments) {
    }

    private final SupplierLookup suppliers;
    private final SupplierTerms terms;
    private final PurchaseLedgerSource invoices;
    private final DebitNoteLedgerSource debitNotes;
    private final SupplierPaymentLedgerSource payments;
    private final PartyAdjustmentDocs adjustments;
    private final Clock clock;

    SupplierBooks(SupplierLookup suppliers, SupplierTerms terms, PurchaseLedgerSource invoices,
            DebitNoteLedgerSource debitNotes, SupplierPaymentLedgerSource payments, PartyAdjustmentDocs adjustments, Clock clock) {
        this.adjustments = adjustments;
        this.suppliers = suppliers;
        this.terms = terms;
        this.invoices = invoices;
        this.debitNotes = debitNotes;
        this.payments = payments;
        this.clock = clock;
    }

    Books load(UUID tenantId, UUID supplierId) {
        SupplierRef supplier = suppliers.find(tenantId, supplierId).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
        SupplierTerms.Terms t = terms.find(tenantId, supplierId).orElse(new SupplierTerms.Terms(null, null, null));
        List<Doc> all = new ArrayList<>();
        invoices.postedInvoices(tenantId, supplierId).forEach(i -> all.add(new Doc(DocType.PURCHASE_INVOICE, i.id(),
                i.docNo(), i.docDate(), i.branchId(), i.branchName(), i.amount())));
        debitNotes.postedDebitNotes(tenantId, supplierId).forEach(d -> all.add(new Doc(DocType.DEBIT_NOTE, d.id(),
                d.docNo(), d.docDate(), d.branchId(), d.branchName(), d.amount())));
        List<PaymentFact> facts = new ArrayList<>();
        payments.countedPayments(tenantId, supplierId).forEach(p -> {
            all.add(new Doc(DocType.PAYMENT, p.id(), p.docNo(), p.paymentDate(), p.branchId(), p.branchName(), p.amount()));
            facts.add(new PaymentFact(p.id(), p.amount(), p.allocations()));
        });
        // A contra voucher with the same business as a customer: money set off, on account (no bill is named).
        adjustments.forSupplier(tenantId, supplierId).forEach(d -> {
            all.add(d);
            facts.add(new PaymentFact(d.id(), d.amount(), java.util.Map.of()));
        });
        all.sort(SupplierLedgerMaths.ORDER);
        return new Books(supplier, t, all, facts);
    }

    /** The as-of date: today (India) when none is given; a future date is a 400. */
    LocalDate asOf(LocalDate asOfParam) {
        return resolveAsOf(asOfParam, clock);
    }

    /** Shared by the supplier and customer outstanding pages: one rule for "as of". */
    static LocalDate resolveAsOf(LocalDate asOfParam, Clock clock) {
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        LocalDate asOf = asOfParam == null ? today : asOfParam;
        if (asOf.isAfter(today)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PARTY_LEDGER_ASOF_INVALID",
                    "The as-of date can't be in the future.");
        }
        return asOf;
    }
}
