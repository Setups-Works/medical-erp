package com.setupsworks.marunthagam.common.history;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * The refill pattern of one customer (CRM-01): for each medicine bought on at least {@code minPurchases} different
 * dates, how often and how far apart. Descriptive only, never a forecast.
 * <p>
 * Rules (mine, Prakalya to confirm): a purchase is a medicine on a posted bill, and bills of the same day count once
 * for that medicine; the typical gap is the MEDIAN of the day gaps between consecutive purchase dates (an even count
 * takes the two middle gaps' average, a half rounded up to a whole day); "expected next" is the last purchase date plus
 * the typical gap, even when that day has passed; cash and credit bills are not told apart; quantities are not used;
 * the medicine's name is the one on its latest bill.
 */
public final class RefillPatternMaths {

    private RefillPatternMaths() {
    }

    /** One medicine bought on one date. */
    public record Purchase(UUID itemId, String itemName, LocalDate date) {
    }

    public record Refill(UUID itemId, String itemName, int purchases, LocalDate lastPurchaseDate, int typicalGapDays,
            LocalDate expectedNext) {
    }

    /**
     * Most purchases first, then latest purchase first, then name (case-ignored) and id, so the order is stable. At most
     * {@code top} rows; medicines bought fewer than {@code minPurchases} times are left out.
     */
    public static List<Refill> compute(List<Purchase> purchases, int minPurchases, int top) {
        Map<UUID, TreeMap<LocalDate, String>> byItem = new LinkedHashMap<>();
        for (Purchase p : purchases) {
            byItem.computeIfAbsent(p.itemId(), k -> new TreeMap<>()).put(p.date(), p.itemName());
        }
        List<Refill> all = new ArrayList<>();
        for (Map.Entry<UUID, TreeMap<LocalDate, String>> e : byItem.entrySet()) {
            TreeMap<LocalDate, String> dates = e.getValue();
            if (dates.size() < Math.max(2, minPurchases)) {
                continue;
            }
            List<Integer> gaps = gaps(new ArrayList<>(dates.keySet()));
            int typical = median(gaps);
            LocalDate last = dates.lastKey();
            all.add(new Refill(e.getKey(), dates.get(last), dates.size(), last, typical, last.plusDays(typical)));
        }
        all.sort(Comparator.comparingInt(Refill::purchases).reversed()
                .thenComparing(Refill::lastPurchaseDate, Comparator.reverseOrder())
                .thenComparing(Refill::itemName, String.CASE_INSENSITIVE_ORDER).thenComparing(Refill::itemId));
        return all.size() <= top ? all : List.copyOf(all.subList(0, Math.max(top, 0)));
    }

    /** Day gaps between consecutive dates, in date order. */
    public static List<Integer> gaps(List<LocalDate> sortedDates) {
        List<Integer> gaps = new ArrayList<>();
        for (int i = 1; i < sortedDates.size(); i++) {
            gaps.add((int) ChronoUnit.DAYS.between(sortedDates.get(i - 1), sortedDates.get(i)));
        }
        return gaps;
    }

    /** The median of at least one gap; the average of the two middle values when the count is even, a half rounded up. */
    public static int median(List<Integer> gaps) {
        List<Integer> sorted = gaps.stream().sorted().toList();
        int n = sorted.size();
        if (n == 0) {
            throw new IllegalArgumentException("a median needs at least one gap");
        }
        if (n % 2 == 1) {
            return sorted.get(n / 2);
        }
        return (sorted.get(n / 2 - 1) + sorted.get(n / 2) + 1) / 2;
    }
}
