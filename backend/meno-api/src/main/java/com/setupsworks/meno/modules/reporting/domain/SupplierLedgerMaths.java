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
     * One amount that was owed: a bill, or the supplier's Cr opening balance ({@code doc} null, {@code due} null =
     * undated, oldest). {@code open} is what is left after credits are applied oldest first.
     */
    public record OpenItem(Doc doc, LocalDate due, BigDecimal amount, BigDecimal open) {

        public BigDecimal settled() {
            return amount.subtract(open);
        }
    }

    /** {@code items} are oldest first (opening, then bills by due date); {@code unapplied} = credits beyond everything owed. */
    public record Settlement(List<OpenItem> items, BigDecimal unapplied) {
    }

    /**
     * Applies credits (debit notes, and an opening balance that is Dr) to what is owed, oldest first (FIFO by due date).
     * An opening balance that is Cr has no date, so it is the oldest amount. This is the one FIFO of the supplier
     * pages: the ageing and the open-bills view both read it. {@code dueDates} gives each invoice's due date.
     */
    public static Settlement settle(BigDecimal signedOpening, List<Doc> docs, java.util.function.Function<Doc, LocalDate> dueDates) {
        List<OpenItem> owed = new ArrayList<>();
        BigDecimal credits = BigDecimal.ZERO;
        if (signedOpening.signum() > 0) {
            owed.add(new OpenItem(null, null, signedOpening, signedOpening));
        } else {
            credits = credits.add(signedOpening.negate());
        }
        List<Doc> invoices = docs.stream().filter(Doc::isCredit)
                .sorted(Comparator.comparing((Doc d) -> dueDates.apply(d)).thenComparing(ORDER)).toList();
        for (Doc d : invoices) {
            BigDecimal amount = money(d.amount());
            owed.add(new OpenItem(d, dueDates.apply(d), amount, amount));
        }
        for (Doc d : docs) {
            if (!d.isCredit()) {
                credits = credits.add(money(d.amount()));
            }
        }
        List<OpenItem> settled = new ArrayList<>(owed.size());
        BigDecimal remaining = credits;
        for (OpenItem i : owed) {
            BigDecimal take = remaining.min(i.amount());
            remaining = remaining.subtract(take);
            settled.add(new OpenItem(i.doc(), i.due(), i.amount(), i.amount().subtract(take)));
        }
        return new Settlement(settled, money(remaining));
    }

    /** Days past due as of {@code asOf}; 0 when not yet due (or undated, which has no age to count). */
    public static long daysOverdue(LocalDate due, LocalDate asOf) {
        return due == null ? 0 : Math.max(0, ChronoUnit.DAYS.between(due, asOf));
    }

    /** The label of the bucket an amount due on {@code due} falls in (undated = the last bucket). */
    public static String bucketLabel(LocalDate due, LocalDate asOf, List<Integer> bucketDays) {
        return bucket(bucketIndex(due, asOf, bucketDays), bucketDays, BigDecimal.ZERO).label();
    }

    /**
     * Ageing of what is still owed on bills: {@link #settle} then each open amount into its bucket by days past due
     * ({@code asOf - due}). {@code bucketDays} are the upper edges (30, 60, 90 gives five buckets).
     */
    public static Ageing ageing(BigDecimal signedOpening, List<Doc> docs, java.util.function.Function<Doc, LocalDate> dueDates,
            LocalDate asOf, List<Integer> bucketDays) {
        Settlement settlement = settle(signedOpening, docs, dueDates);
        BigDecimal[] sums = new BigDecimal[bucketDays.size() + 2];
        java.util.Arrays.fill(sums, BigDecimal.ZERO.setScale(SCALE));
        for (OpenItem i : settlement.items()) {
            if (i.open().signum() > 0) {
                int b = bucketIndex(i.due(), asOf, bucketDays);
                sums[b] = sums[b].add(i.open());
            }
        }
        List<Bucket> buckets = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO.setScale(SCALE);
        for (int i = 0; i < sums.length; i++) {
            buckets.add(bucket(i, bucketDays, money(sums[i])));
            total = total.add(sums[i]);
        }
        return new Ageing(buckets, money(total), settlement.unapplied());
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
