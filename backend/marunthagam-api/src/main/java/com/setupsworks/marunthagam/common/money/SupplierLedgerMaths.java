package com.setupsworks.marunthagam.common.money;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pure supplier-ledger maths (PTY-06): the running balance and the ageing of what is still owed. No I/O, no clock.
 * <p>
 * Sign convention: a balance is "what the business owes the supplier"; positive = Cr (we owe), negative = Dr (the
 * supplier owes us, for example an advance or a debit note larger than the bills). A posted purchase invoice is a
 * credit (we owe more), a posted debit note and a payment to the supplier are debits (we owe less). Money is exact
 * BigDecimal at 4 places, HALF_UP.
 * <p>
 * Shared kernel: the supplier ledger and outstanding pages (reporting) and the supplier payment allocation check
 * (payment) must agree on what is open, so they all call this one class.
 */
public final class SupplierLedgerMaths {

    public static final int SCALE = 4;

    public enum DocType { PURCHASE_INVOICE, DEBIT_NOTE, PAYMENT }

    /** One posted document. {@code amount} is positive. */
    public record Doc(DocType type, UUID id, String docNo, LocalDate date, UUID branchId, String branchName,
            BigDecimal amount) {

        public boolean isCredit() {
            return type == DocType.PURCHASE_INVOICE;
        }
    }

    /**
     * A payment made to the supplier, with what it was allocated to. {@code amount} is the whole payment (a PAYMENT
     * {@link Doc} of the same id carries it into the ledger); what is not allocated is "on account".
     */
    public record PaymentFact(UUID id, BigDecimal amount, Map<UUID, BigDecimal> allocations) {
    }

    /**
     * What payments do to the open bills: {@code allocated} is taken off the chosen bill first, {@code onAccount}
     * (payment amounts not allocated to a bill that is in the books) clears the oldest bills with the debit notes.
     */
    public record Applied(Map<UUID, BigDecimal> allocated, BigDecimal onAccount) {

        public static final Applied NONE = new Applied(Map.of(), BigDecimal.ZERO.setScale(SCALE));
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

    /**
     * Splits the payments among {@code docs} (only the PAYMENT docs in this list count, so a date or branch filter
     * applies to payments as it does to everything else): what each bill was paid directly, and what stays on account
     * (the part allocated to a bill that is not among {@code docs}, for example a reversed one, is on account too).
     */
    public static Applied applied(Collection<Doc> docs, Collection<PaymentFact> payments) {
        Set<UUID> paymentIds = new HashSet<>();
        Set<UUID> invoiceIds = new HashSet<>();
        for (Doc d : docs) {
            (d.type() == DocType.PAYMENT ? paymentIds : invoiceIds).add(d.id());
        }
        Map<UUID, BigDecimal> allocated = new HashMap<>();
        BigDecimal onAccount = BigDecimal.ZERO;
        for (PaymentFact p : payments) {
            if (!paymentIds.contains(p.id())) {
                continue;
            }
            BigDecimal matched = BigDecimal.ZERO;
            for (Map.Entry<UUID, BigDecimal> a : p.allocations().entrySet()) {
                if (invoiceIds.contains(a.getKey())) {
                    allocated.merge(a.getKey(), money(a.getValue()), BigDecimal::add);
                    matched = matched.add(a.getValue());
                }
            }
            onAccount = onAccount.add(money(p.amount()).subtract(money(matched)));
        }
        return new Applied(allocated, money(onAccount));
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
    public record OpenItem(Doc doc, LocalDate due, BigDecimal amount, BigDecimal open, BigDecimal paid) {

        public OpenItem(Doc doc, LocalDate due, BigDecimal amount, BigDecimal open) {
            this(doc, due, amount, open, BigDecimal.ZERO.setScale(SCALE));
        }

        /** Everything that cleared this item: payments allocated to it, then debit notes and on-account payments. */
        public BigDecimal settled() {
            return amount.subtract(open);
        }

        /** The part cleared by debit notes (and on-account payments), not by a payment allocated to this bill. */
        public BigDecimal settledByCredits() {
            return settled().subtract(paid);
        }
    }

    /** {@code items} are oldest first (opening, then bills by due date); {@code unapplied} = credits beyond everything owed. */
    public record Settlement(List<OpenItem> items, BigDecimal unapplied) {
    }

    /**
     * Applies credits to what is owed. A payment allocated to a bill comes off that bill FIRST; then the debit notes,
     * the payments on account and an opening balance that is Dr clear what is left, oldest first (FIFO by due date).
     * An opening balance that is Cr has no date, so it is the oldest amount. This is the one FIFO of the supplier
     * pages: the ageing and the open-bills view both read it. {@code dueDates} gives each invoice's due date.
     */
    public static Settlement settle(BigDecimal signedOpening, List<Doc> docs, java.util.function.Function<Doc, LocalDate> dueDates,
            Applied applied) {
        List<OpenItem> owed = new ArrayList<>();
        BigDecimal credits = applied.onAccount();
        if (signedOpening.signum() > 0) {
            owed.add(new OpenItem(null, null, signedOpening, signedOpening));
        } else {
            credits = credits.add(signedOpening.negate());
        }
        List<Doc> invoices = docs.stream().filter(d -> d.type() == DocType.PURCHASE_INVOICE)
                .sorted(Comparator.comparing((Doc d) -> dueDates.apply(d)).thenComparing(ORDER)).toList();
        for (Doc d : invoices) {
            BigDecimal amount = money(d.amount());
            BigDecimal paid = money(applied.allocated().getOrDefault(d.id(), BigDecimal.ZERO)).min(amount);
            // The part of a payment that does not fit the bill is not lost: it clears the oldest bills like on-account money.
            credits = credits.add(money(applied.allocated().getOrDefault(d.id(), BigDecimal.ZERO)).subtract(paid));
            owed.add(new OpenItem(d, dueDates.apply(d), amount, amount.subtract(paid), paid));
        }
        for (Doc d : docs) {
            if (d.type() == DocType.DEBIT_NOTE) {
                credits = credits.add(money(d.amount()));
            }
        }
        List<OpenItem> settled = new ArrayList<>(owed.size());
        BigDecimal remaining = credits;
        for (OpenItem i : owed) {
            BigDecimal take = remaining.min(i.open());
            remaining = remaining.subtract(take);
            settled.add(new OpenItem(i.doc(), i.due(), i.amount(), i.open().subtract(take), i.paid()));
        }
        return new Settlement(settled, money(remaining));
    }

    /** Debit notes only, no payments: the same as {@link #settle(BigDecimal, List, java.util.function.Function, Applied)} with {@link Applied#NONE}. */
    public static Settlement settle(BigDecimal signedOpening, List<Doc> docs, java.util.function.Function<Doc, LocalDate> dueDates) {
        return settle(signedOpening, docs, dueDates, Applied.NONE);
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
        return ageing(signedOpening, docs, dueDates, asOf, bucketDays, Applied.NONE);
    }

    public static Ageing ageing(BigDecimal signedOpening, List<Doc> docs, java.util.function.Function<Doc, LocalDate> dueDates,
            LocalDate asOf, List<Integer> bucketDays, Applied applied) {
        Settlement settlement = settle(signedOpening, docs, dueDates, applied);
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
