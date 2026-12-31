package com.setupsworks.marunthagam.modules.sales.domain;

import java.util.regex.Pattern;

/**
 * E-way bill rules (WHS-07, RESEARCHED_ANSWERS R-69): the field limits of Part B and the indicative validity. Marunthagam prepares
 * data; the portal decides the real validity when the bill is generated.
 */
public final class EwayRules {

    public static final int DISTANCE_MIN = 1;
    public static final int DISTANCE_MAX = 4000;
    public static final int TRANS_DOC_MAX = 30;
    public static final int TRANSPORTER_NAME_MAX = 200;
    public static final int REASON_MAX = 200;
    public static final int BULK_MAX = 50;
    public static final Pattern VEHICLE = Pattern.compile("^[A-Z0-9][A-Z0-9 -]{3,14}$");
    public static final Pattern GSTIN = Pattern.compile("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$");
    public static final Pattern EWB_NO = Pattern.compile("^(?:[0-9]{12}|[0-9]{14})$");

    private EwayRules() {
    }

    /** Days a bill stays valid: regular cargo 1 day up to 200 km and one more per further 200 km or part; over-dimensional cargo the same per 20 km. */
    public static int validityDays(int distanceKm, boolean overDimensional) {
        int slab = overDimensional ? 20 : 200;
        return Math.max(1, (distanceKm + slab - 1) / slab);
    }

    /** The NIC code of a transport mode (Road 1, Rail 2, Air 3, Ship 4). */
    public static String modeCode(String mode) {
        return switch (mode) {
            case "ROAD" -> "1";
            case "RAIL" -> "2";
            case "AIR" -> "3";
            default -> "4";
        };
    }
}
