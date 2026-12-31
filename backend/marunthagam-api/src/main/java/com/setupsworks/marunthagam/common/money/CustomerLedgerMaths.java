package com.setupsworks.marunthagam.common.money;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Pure customer-ledger maths (PTY-06, customer side): the running balance of what a customer owes the business. No
 * I/O, no clock. The twin of {@link SupplierLedgerMaths} with the sides turned round.
 * <p>
 * Sign convention: a balance is "what the customer owes us"; positive = Dr (the customer owes us), negative = Cr (we
 * owe the customer, for example a credit note larger than the bills). A posted sales invoice is a debit (the customer
 * owes more); a posted credit note is a credit (the customer owes less). Money is exact BigDecimal at 4 places,
 * HALF_UP, through {@link SupplierLedgerMaths#money} so there is one rounding rule. A receipt (recorded, or paid at
 * the counter) is a credit that clears the invoice it was allocated to first.
 */
public final class CustomerLedgerMaths {

    /** An interest note is a debit like an invoice; a contra voucher is a credit like a credit note. */
    public enum DocType { SALES_INVOICE, CREDIT_NOTE, INTEREST_NOTE, CONTRA, RECEIPT }

    /** One posted document. {@code amount} is positive. */
    public record Doc(DocType type, UUID id, String docNo, LocalDate date, UUID branchId, String branchName,
            BigDecimal amount) {

        public boolean isDebit() {
            return type == DocType.SALES_INVOICE || type == DocType.INTEREST_NOTE;
        }
    }

    public record Row(Doc doc, BigDecimal debit, BigDecimal credit, BigDecimal balance) {
    }

    private CustomerLedgerMaths() {
    }

    /** Oldest first; on one day invoices come before credit notes so a same-day note never shows a false Cr; then by id. */
    public static final Comparator<Doc> ORDER = Comparator.comparing(Doc::date)
            .thenComparing(d -> d.isDebit() ? 0 : 1).thenComparing(Doc::id);

    /** The opening figure as a signed balance: DR positive, CR negative; none recorded = 0. */
    public static BigDecimal signedOpening(BigDecimal amount, String side) {
        if (amount == null || side == null) {
            return SupplierLedgerMaths.money(BigDecimal.ZERO);
        }
        return SupplierLedgerMaths.money("CR".equals(side) ? amount.negate() : amount);
    }

    /** Net movement of a document list: debits minus credits. */
    public static BigDecimal net(List<Doc> docs) {
        BigDecimal sum = BigDecimal.ZERO;
        for (Doc d : docs) {
            // each amount is rounded first, exactly as the rows do, so the carried-forward balance equals the row balances
            BigDecimal amount = SupplierLedgerMaths.money(d.amount());
            sum = d.isDebit() ? sum.add(amount) : sum.subtract(amount);
        }
        return SupplierLedgerMaths.money(sum);
    }

    /** Rows for the documents (already in {@link #ORDER}) with the running balance starting from {@code opening}. */
    public static List<Row> rows(BigDecimal opening, List<Doc> docs) {
        List<Row> rows = new ArrayList<>(docs.size());
        BigDecimal balance = SupplierLedgerMaths.money(opening);
        BigDecimal zero = SupplierLedgerMaths.money(BigDecimal.ZERO);
        for (Doc d : docs) {
            BigDecimal amount = SupplierLedgerMaths.money(d.amount());
            balance = d.isDebit() ? balance.add(amount) : balance.subtract(amount);
            rows.add(new Row(d, d.isDebit() ? amount : zero, d.isDebit() ? zero : amount, balance));
        }
        return rows;
    }

    /** DR, CR or NIL for a signed balance. */
    public static String side(BigDecimal signed) {
        int s = signed.signum();
        return s > 0 ? "DR" : s < 0 ? "CR" : "NIL";
    }

    // ---- Outstanding (open invoices and their age) ----------------------------------------------------------------
    // The customer side of the supplier outstanding view runs on the SAME FIFO and ageing buckets as the supplier
    // pages (one settlement rule in the codebase): an invoice is "owed" (the supplier side's bill) and a credit note is
    // a credit (the supplier side's debit note). Receipts from customers are not recorded yet, so there is no payment.

    /** The invoice's due date: the invoice date plus the customer's credit days (the invoice date when none is recorded). */
    public static LocalDate due(LocalDate docDate, Integer creditDays) {
        return creditDays == null ? docDate : docDate.plusDays(creditDays);
    }

    private static SupplierLedgerMaths.Doc owedForm(Doc d) {
        return new SupplierLedgerMaths.Doc(d.isDebit() ? SupplierLedgerMaths.DocType.PURCHASE_INVOICE
                : d.type() == DocType.RECEIPT ? SupplierLedgerMaths.DocType.PAYMENT : SupplierLedgerMaths.DocType.DEBIT_NOTE, d.id(), d.docNo(), d.date(), d.branchId(), d.branchName(),
                d.amount());
    }

    /**
     * Credit notes and a Cr opening balance (negative {@code signedOpening}) clear the oldest invoices first (FIFO by
     * due date); a Dr opening balance has no date, so it is the oldest amount. Items come oldest first, opening first
     * (its {@code doc} is null); {@code unapplied} is credit beyond everything owed.
     */
    public static SupplierLedgerMaths.Settlement settle(BigDecimal signedOpening, List<Doc> docs, Integer creditDays) {
        return SupplierLedgerMaths.settle(signedOpening, docs.stream().map(CustomerLedgerMaths::owedForm).toList(),
                d -> due(d.date(), creditDays));
    }

    /** Ageing of what is still owed on invoices after {@link #settle}, by days past due, with the configured bucket edges. */
    public static SupplierLedgerMaths.Ageing ageing(BigDecimal signedOpening, List<Doc> docs, Integer creditDays,
            LocalDate asOf, List<Integer> bucketDays) {
        return SupplierLedgerMaths.ageing(signedOpening, docs.stream().map(CustomerLedgerMaths::owedForm).toList(),
                d -> due(d.date(), creditDays), asOf, bucketDays);
    }

    /** As {@link #settle(BigDecimal, List, Integer)} with each document's own due date (opening bills carry theirs). */
    public static SupplierLedgerMaths.Settlement settle(BigDecimal signedOpening, List<Doc> docs,
            java.util.function.Function<SupplierLedgerMaths.Doc, LocalDate> dueDates) {
        return SupplierLedgerMaths.settle(signedOpening, docs.stream().map(CustomerLedgerMaths::owedForm).toList(),
                dueDates);
    }

    /** As {@link #ageing(BigDecimal, List, Integer, LocalDate, List)} with each document's own due date. */
    public static SupplierLedgerMaths.Ageing ageing(BigDecimal signedOpening, List<Doc> docs,
            java.util.function.Function<SupplierLedgerMaths.Doc, LocalDate> dueDates, LocalDate asOf,
            List<Integer> bucketDays) {
        return SupplierLedgerMaths.ageing(signedOpening, docs.stream().map(CustomerLedgerMaths::owedForm).toList(),
                dueDates, asOf, bucketDays);
    }

    /** {@link #settle} with receipts taken off the invoices they name first. */
    public static SupplierLedgerMaths.Settlement settle(BigDecimal signedOpening, List<Doc> docs,
            java.util.function.Function<SupplierLedgerMaths.Doc, LocalDate> dueDates,
            List<SupplierLedgerMaths.PaymentFact> receipts) {
        var owed = docs.stream().map(CustomerLedgerMaths::owedForm).toList();
        return SupplierLedgerMaths.settle(signedOpening, owed, dueDates, SupplierLedgerMaths.applied(owed, receipts));
    }

    /** {@link #ageing} with the same receipts. */
    public static SupplierLedgerMaths.Ageing ageing(BigDecimal signedOpening, List<Doc> docs,
            java.util.function.Function<SupplierLedgerMaths.Doc, LocalDate> dueDates, LocalDate asOf,
            List<Integer> bucketDays, List<SupplierLedgerMaths.PaymentFact> receipts) {
        var owed = docs.stream().map(CustomerLedgerMaths::owedForm).toList();
        return SupplierLedgerMaths.ageing(signedOpening, owed, dueDates, asOf, bucketDays,
                SupplierLedgerMaths.applied(owed, receipts));
    }
}
