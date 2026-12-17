package com.setupsworks.meno.modules.reporting.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Pure supplier-ledger maths (PTY-06): the running balance and the ageing of what is still owed. No I/O, no clock.
 * <p>
 * Sign convention: a balance is "what the business owes the supplier"; positive = Cr (we owe), negative = Dr (the
 * supplier owes us, for example an advance or a debit note larger than the bills). A posted purchase invoice is a
 * credit (we owe more), a posted debit note a debit (we owe less). Money is exact BigDecimal at 4 places, HALF_UP.
 */
public final class SupplierLedgerMaths {

    public static final int SCALE = 4;

    public enum DocType { PURCHASE_INVOICE, DEBIT_NOTE }

    /** One posted document. {@code amount} is positive. */
    public record Doc(DocType type, UUID id, String docNo, LocalDate date, UUID branchId, String branchName,
            BigDecimal amount) {

        public boolean isCredit() {
            return type == DocType.PURCHASE_INVOICE;
        }
    }

    public record Row(Doc doc, BigDecimal debit, BigDecimal credit, BigDecimal balance) {
    }

    public record Bucket(String label, Integer fromDays, Integer toDays, BigDecimal amount) {
    }

    public record Ageing(List<Bucket> buckets, BigDecimal total, BigDecimal unappliedCredit) {
    }

    private SupplierLedgerMaths() {
    }

    /** Oldest first; on one day bills come before debit notes so a same-day note never shows a false Dr; then by id. */
    public static final Comparator<Doc> ORDER = Comparator.comparing(Doc::date)
            .thenComparing(d -> d.type() == DocType.PURCHASE_INVOICE ? 0 : 1).thenComparing(Doc::id);

    public static BigDecimal money(BigDecimal v) {
        return v.setScale(SCALE, java.math.RoundingMode.HALF_UP);
    }

    /** The opening figure as a signed balance: CR positive, DR negative; none recorded = 0. */
    public static BigDecimal signedOpening(BigDecimal amount, String side) {
        if (amount == null || side == null) {
            return money(BigDecimal.ZERO);
        }
        return money("DR".equals(side) ? amount.negate() : amount);
    }

    /** Net movement of a document list: credits minus debits. */
    public static BigDecimal net(List<Doc> docs) {
        BigDecimal sum = BigDecimal.ZERO;
        for (Doc d : docs) {
            sum = d.isCredit() ? sum.add(d.amount()) : sum.subtract(d.amount());
        }
        return money(sum);
    }

    /** Rows for the documents (already in {@link #ORDER}) with the running balance starting from {@code opening}. */
    public static List<Row> rows(BigDecimal opening, List<Doc> docs) {
        List<Row> rows = new ArrayList<>(docs.size());
        BigDecimal balance = money(opening);
        for (Doc d : docs) {
            BigDecimal amount = money(d.amount());
            balance = d.isCredit() ? balance.add(amount) : balance.subtract(amount);
            rows.add(new Row(d, d.isCredit() ? BigDecimal.ZERO.setScale(SCALE) : amount,
                    d.isCredit() ? amount : BigDecimal.ZERO.setScale(SCALE), balance));
        }
        return rows;
    }

    /** CR, DR or NIL for a signed balance. */
    public static String side(BigDecimal signed) {
        int s = signed.signum();
        return s > 0 ? "CR" : s < 0 ? "DR" : "NIL";
    }

    /**
     * Ageing of what is still owed on bills. Credits (debit notes, and an opening balance that is Dr) are applied to
     * the oldest bills first (FIFO by due date). An opening balance that is Cr has no date, so it counts as the oldest
     * amount and lands in the last bucket. {@code dueDates} gives each invoice's due date; days past due =
     * {@code asOf - due}. {@code bucketDays} are the upper edges (30, 60, 90 gives five buckets).
     */
    public static Ageing ageing(BigDecimal signedOpening, List<Doc> docs, java.util.function.Function<Doc, LocalDate> dueDates,
            LocalDate asOf, List<Integer> bucketDays) {
        List<BigDecimal> amounts = new ArrayList<>();
        List<LocalDate> due = new ArrayList<>();
        BigDecimal credits = BigDecimal.ZERO;
        if (signedOpening.signum() > 0) {
            amounts.add(signedOpening);
            due.add(null); // undated: oldest
        } else {
            credits = credits.add(signedOpening.negate());
        }
        List<Doc> invoices = docs.stream().filter(Doc::isCredit)
                .sorted(Comparator.comparing((Doc d) -> dueDates.apply(d)).thenComparing(ORDER)).toList();
        for (Doc d : invoices) {
            amounts.add(money(d.amount()));
            due.add(dueDates.apply(d));
        }
        for (Doc d : docs) {
            if (!d.isCredit()) {
                credits = credits.add(money(d.amount()));
            }
        }

        BigDecimal[] sums = new BigDecimal[bucketDays.size() + 2];
        java.util.Arrays.fill(sums, BigDecimal.ZERO.setScale(SCALE));
        BigDecimal remaining = credits;
        for (int i = 0; i < amounts.size(); i++) {
            BigDecimal take = remaining.min(amounts.get(i));
            remaining = remaining.subtract(take);
            BigDecimal open = amounts.get(i).subtract(take);
            if (open.signum() > 0) {
                int b = bucketIndex(due.get(i), asOf, bucketDays);
                sums[b] = sums[b].add(open);
            }
        }
        List<Bucket> buckets = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO.setScale(SCALE);
        for (int i = 0; i < sums.length; i++) {
            buckets.add(bucket(i, bucketDays, money(sums[i])));
            total = total.add(sums[i]);
        }
        return new Ageing(buckets, money(total), money(remaining));
    }

    /** 0 = not yet due (days past due 0 or less), then one bucket per edge, last = over the final edge. Undated = last. */
    private static int bucketIndex(LocalDate due, LocalDate asOf, List<Integer> bucketDays) {
        if (due == null) {
            return bucketDays.size() + 1;
        }
        long late = ChronoUnit.DAYS.between(due, asOf);
        if (late <= 0) {
            return 0;
        }
        for (int i = 0; i < bucketDays.size(); i++) {
            if (late <= bucketDays.get(i)) {
                return i + 1;
            }
        }
        return bucketDays.size() + 1;
    }

    private static Bucket bucket(int i, List<Integer> edges, BigDecimal amount) {
        if (i == 0) {
            return new Bucket("Not yet due", null, 0, amount);
        }
        if (i <= edges.size()) {
            int from = i == 1 ? 1 : edges.get(i - 2) + 1;
            int to = edges.get(i - 1);
            return new Bucket(from + " to " + to + " days", from, to, amount);
        }
        int last = edges.get(edges.size() - 1);
        return new Bucket("Over " + last + " days", last + 1, null, amount);
    }
}
