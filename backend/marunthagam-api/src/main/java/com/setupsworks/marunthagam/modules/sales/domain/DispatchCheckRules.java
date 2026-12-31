package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Dispatch checking (WHS-19): compares what the checkers scanned with what the challan says is in the parcels. The goods
 * on a challan line are its quantity plus its free quantity. No Spring, no database.
 */
public final class DispatchCheckRules {

    public static final int BATCH_MAX = 40;

    /** What one medicine looks like after the scans. */
    public enum Outcome { MATCH, SHORT, OVER, UNEXPECTED }

    public record Expected(UUID itemId, BigDecimal qty) {
    }

    public record Scanned(UUID itemId, BigDecimal qty) {
    }

    public record Row(UUID itemId, BigDecimal expected, BigDecimal scanned, Outcome outcome) {
    }

    private DispatchCheckRules() {
    }

    /** One row per medicine of the challan, then one per scanned medicine that is not on it. */
    public static List<Row> reconcile(List<Expected> expected, List<Scanned> scans) {
        Map<UUID, BigDecimal> scannedByItem = new LinkedHashMap<>();
        for (Scanned s : scans) {
            scannedByItem.merge(s.itemId(), s.qty(), BigDecimal::add);
        }
        List<Row> rows = new ArrayList<>();
        for (Expected e : expected) {
            BigDecimal got = scannedByItem.remove(e.itemId());
            BigDecimal scanned = got == null ? BigDecimal.ZERO : got;
            int c = scanned.compareTo(e.qty());
            rows.add(new Row(e.itemId(), e.qty(), scanned, c == 0 ? Outcome.MATCH : c < 0 ? Outcome.SHORT : Outcome.OVER));
        }
        scannedByItem.forEach((item, qty) -> rows.add(new Row(item, BigDecimal.ZERO, qty, Outcome.UNEXPECTED)));
        return rows;
    }

    public static boolean allMatch(List<Row> rows) {
        return !rows.isEmpty() && rows.stream().allMatch(r -> r.outcome() == Outcome.MATCH);
    }
}
