package com.setupsworks.marunthagam.modules.purchase.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * GRN check-in (WHS-19): compares what the checkers scanned with what the goods received note says arrived. The pieces
 * to shelve on a line are received + free - damaged (damaged pieces are part of "received" and go to the damaged
 * stock, not onto a rack). A line with nothing to shelve expects nothing. One row per medicine and batch. No Spring, no
 * database. ⚠ The counting rule is this task's own (Prakalya to confirm).
 */
public final class GrnCheckRules {

    public static final int BATCH_MAX = 30;

    public enum Outcome { MATCH, SHORT, OVER, UNEXPECTED }

    /** Medicine + batch; the batch is compared without regard to case, like the stock batch lookup. */
    public record Key(UUID itemId, String batchNo) {
        public Key {
            batchNo = batchNo.trim().toUpperCase(Locale.ROOT);
        }
    }

    public record Expected(Key key, BigDecimal qty) {
    }

    public record Scanned(Key key, BigDecimal qty) {
    }

    public record Row(Key key, BigDecimal expected, BigDecimal scanned, Outcome outcome) {
    }

    private GrnCheckRules() {
    }

    /** What a GRN line asks the checkers to put on racks. Never negative. */
    public static BigDecimal toShelve(BigDecimal received, BigDecimal free, BigDecimal damaged) {
        BigDecimal v = received.add(free).subtract(damaged);
        return v.signum() < 0 ? BigDecimal.ZERO : v;
    }

    /** One row per expected medicine + batch (lines with nothing to shelve are left out), then the unexpected ones. */
    public static List<Row> reconcile(List<Expected> expected, List<Scanned> scans) {
        Map<Key, BigDecimal> scannedByKey = new LinkedHashMap<>();
        for (Scanned s : scans) {
            scannedByKey.merge(s.key(), s.qty(), BigDecimal::add);
        }
        List<Row> rows = new ArrayList<>();
        for (Expected e : expected) {
            if (e.qty().signum() == 0 && !scannedByKey.containsKey(e.key())) {
                continue;
            }
            BigDecimal got = scannedByKey.remove(e.key());
            BigDecimal scanned = got == null ? BigDecimal.ZERO : got;
            int c = scanned.compareTo(e.qty());
            rows.add(new Row(e.key(), e.qty(), scanned, c == 0 ? Outcome.MATCH : c < 0 ? Outcome.SHORT : Outcome.OVER));
        }
        scannedByKey.forEach((key, qty) -> rows.add(new Row(key, BigDecimal.ZERO, qty, Outcome.UNEXPECTED)));
        return rows;
    }

    public static boolean allMatch(List<Row> rows) {
        return !rows.isEmpty() && rows.stream().allMatch(r -> r.outcome() == Outcome.MATCH);
    }
}
