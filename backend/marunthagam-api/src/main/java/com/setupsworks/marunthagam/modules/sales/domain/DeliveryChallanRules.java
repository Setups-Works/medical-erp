package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.LocalDate;
import java.util.Locale;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import org.springframework.http.HttpStatus;

/** Field rules of a delivery challan (WHS-05, WHS-20). The quantities use {@link SalesOrderRules}. No Spring, no database. */
public final class DeliveryChallanRules {

    public static final int PARCELS_MAX = 999;
    public static final int NOTES_MAX = 500;
    public static final int REASON_MAX = 200;
    public static final int LR_MAX = 30;
    public static final int RECEIVED_BY_MAX = 100;
    /** Same shape as the database CHECK: letters, digits, spaces and hyphens, 4 to 15 characters. */
    public static final String VEHICLE_PATTERN = "^[A-Z0-9][A-Z0-9 -]{3,14}$";
    public static final String VEHICLE_MESSAGE = "Enter the vehicle number with letters and digits only, 4 to 15 characters.";

    private static final Pattern VEHICLE = Pattern.compile(VEHICLE_PATTERN);

    private DeliveryChallanRules() {
    }

    public static int parcels(Integer value) {
        if (value == null || value < 1 || value > PARCELS_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_CHALLAN_PARCELS_INVALID",
                    "Enter the number of parcels, 1 to " + PARCELS_MAX + ".").setProperty("field", "parcels");
        }
        return value;
    }

    /** Upper-case, single spaces; null when empty. */
    public static String vehicle(String text) {
        String t = SalesOrderRules.clean(text);
        if (t == null) {
            return null;
        }
        String v = t.toUpperCase(Locale.ROOT).replaceAll("\\s+", " ");
        if (!VEHICLE.matcher(v).matches()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_CHALLAN_VEHICLE_INVALID", VEHICLE_MESSAGE)
                    .setProperty("field", "vehicleNo");
        }
        return v;
    }

    public static String lrNo(String text) {
        String t = SalesOrderRules.clean(text);
        if (t != null && t.length() > LR_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_CHALLAN_LR_INVALID",
                    "The L.R. number can be at most " + LR_MAX + " characters.").setProperty("field", "lrNo");
        }
        return t;
    }

    /** The L.R. date can't be before the challan date. */
    public static void checkLrDate(LocalDate lrDate, LocalDate docDate) {
        if (lrDate != null && lrDate.isBefore(docDate)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_CHALLAN_LR_DATE_INVALID",
                    "The L.R. date can't be before the challan date.").setProperty("field", "lrDate");
        }
    }

    public static String receivedBy(String text) {
        String t = SalesOrderRules.clean(text);
        if (t == null || t.length() > RECEIVED_BY_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_CHALLAN_RECEIVED_BY_INVALID",
                    "Enter who received the parcels, up to " + RECEIVED_BY_MAX + " characters.")
                    .setProperty("field", "receivedBy");
        }
        return t;
    }
}
