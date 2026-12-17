package com.setupsworks.meno.common.money;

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
 * HALF_UP, through {@link SupplierLedgerMaths#money} so there is one rounding rule. Receipts from customers are not
 * recorded anywhere yet; when they are they are one more credit {@link DocType}.
 */
public final class CustomerLedgerMaths {

    public enum DocType { SALES_INVOICE, CREDIT_NOTE }

    /** One posted document. {@code amount} is positive. */
    public record Doc(DocType type, UUID id, String docNo, LocalDate date, UUID branchId, String branchName,
            BigDecimal amount) {

        public boolean isDebit() {
            return type == DocType.SALES_INVOICE;
        }
    }

    public record Row(Doc doc, BigDecimal debit, BigDecimal credit, BigDecimal balance) {
    }

    private CustomerLedgerMaths() {
    }

    /** Oldest first; on one day invoices come before credit notes so a same-day note never shows a false Cr; then by id. */
    public static final Comparator<Doc> ORDER = Comparator.comparing(Doc::date)
            .thenComparing(d -> d.type() == DocType.SALES_INVOICE ? 0 : 1).thenComparing(Doc::id);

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
}
