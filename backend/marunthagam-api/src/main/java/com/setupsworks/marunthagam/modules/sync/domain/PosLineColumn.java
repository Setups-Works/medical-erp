package com.setupsworks.marunthagam.modules.sync.domain;

import java.util.Arrays;
import java.util.List;

/** Optional POS line fields. The bit values are persisted on the counter and must remain stable. */
public enum PosLineColumn {
    MANUFACTURER(1),
    HSN(2),
    SCHEDULE(4),
    MRP(8),
    DISCOUNT(16),
    TAXABLE(32),
    GST(64);

    private static final int ALL_MASK = Arrays.stream(values()).mapToInt(PosLineColumn::bit).reduce(0, (a, b) -> a | b);

    private final int bit;

    PosLineColumn(int bit) {
        this.bit = bit;
    }

    private int bit() {
        return bit;
    }

    public static int allMask() {
        return ALL_MASK;
    }

    public static int mask(List<PosLineColumn> columns) {
        if (columns == null) {
            return ALL_MASK;
        }
        int mask = 0;
        for (PosLineColumn column : columns) {
            if (column == null || (mask & column.bit) != 0) {
                throw new IllegalArgumentException("Choose each optional POS column at most once.");
            }
            mask |= column.bit;
        }
        return mask;
    }

    public static List<PosLineColumn> fromMask(int mask) {
        if (mask < 0 || (mask & ~ALL_MASK) != 0) {
            throw new IllegalArgumentException("Unknown POS line column bit.");
        }
        return Arrays.stream(values()).filter(column -> (mask & column.bit) != 0).toList();
    }
}
