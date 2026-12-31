package com.setupsworks.marunthagam.modules.compliance.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;

/**
 * Pure rules of the Schedule H / H1 register view, shared by the service and the tests. The register has only the
 * particulars Rule 65(3) names in docs/compliance/RESEARCHED_ANSWERS.md; nothing here invents a statutory format.
 */
public final class ScheduleRegisterRules {

    private ScheduleRegisterRules() {
    }

    /** Upper-case, trimmed; blank is null. */
    public static String code(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim().toUpperCase(Locale.ROOT);
    }

    /** Trimmed, runs of spaces collapsed; blank is null. */
    public static String search(String q) {
        if (q == null) {
            return null;
        }
        String s = q.trim().replaceAll("\\s+", " ");
        return s.isEmpty() ? null : s;
    }

    /** From on or before to, and (when both are given) no more than {@code maxDays} days apart, both days included. */
    public static void checkRange(LocalDate from, LocalDate to, int maxDays) {
        if (from != null && to != null) {
            if (from.isAfter(to)) {
                throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_DATE_RANGE_INVALID",
                        "The start date must be on or before the end date.");
            }
            if (ChronoUnit.DAYS.between(from, to) + 1 > maxDays) {
                throw new MarunthagamException(ErrorKind.INVALID, "COMPLIANCE_REGISTER_RANGE_TOO_LONG",
                        "Choose a date range of " + maxDays + " days or fewer.");
            }
        }
    }

    /**
     * The first day the entry may be discarded: the prescription date plus the schedule's stored retention years.
     * Null when either is unknown. (mine, Prakalya to confirm: the start trigger is R-09; nothing is ever deleted.)
     */
    public static LocalDate keepUntil(LocalDate rxDate, Integer retentionYears) {
        return rxDate == null || retentionYears == null ? null : rxDate.plusYears(retentionYears);
    }

    /** The prescriber's address as one line from the doctor master; null when it holds none (line 1 is the marker). */
    public static String prescriberAddress(String line1, String line2, String city, String district, String pincode) {
        if (line1 == null || line1.isBlank()) {
            return null;
        }
        List<String> parts = new ArrayList<>();
        for (String p : new String[] { line1, line2, city, district, pincode }) {
            if (p != null && !p.isBlank() && !parts.contains(p.trim())) {
                parts.add(p.trim());
            }
        }
        return String.join(", ", parts);
    }

    /** A quantity as plain digits without trailing zeros: 10, 2.5. */
    public static String quantity(BigDecimal q) {
        if (q == null) {
            return "";
        }
        BigDecimal s = q.stripTrailingZeros();
        return (s.scale() < 0 ? s.setScale(0) : s).toPlainString();
    }
}
