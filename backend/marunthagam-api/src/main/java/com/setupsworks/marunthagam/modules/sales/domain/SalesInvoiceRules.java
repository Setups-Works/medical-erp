package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;

/**
 * Pure rules of the sales invoice list (POS-20). No Spring, no database, so they are easy to unit test.
 * ⚠ Rules chosen by the builder, Prakalya to confirm (also in the module AGENTS.md).
 */
public final class SalesInvoiceRules {

    /** The shortest search text the list accepts (same as the other lists). */
    public static final int MIN_SEARCH = 2;

    /**
     * The status filter of the list. A draft is not an invoice yet, so it is only listed when DRAFT is asked for.
     * ALL means POSTED and CANCELLED.
     */
    public enum StatusFilter {
        ALL, POSTED, CANCELLED, DRAFT;

        /** The filter for text typed in the query (any case, spaces around ignored); empty when it is not one. */
        public static Optional<StatusFilter> parse(String text) {
            if (text == null) {
                return Optional.empty();
            }
            try {
                return Optional.of(valueOf(text.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException e) {
                return Optional.empty();
            }
        }
    }

    private SalesInvoiceRules() {
    }

    /** The search text trimmed with inner spaces collapsed; null when nothing was typed. */
    public static String normaliseSearch(String q) {
        if (q == null) {
            return null;
        }
        String s = q.trim().replaceAll("\\s+", " ");
        return s.isEmpty() ? null : s;
    }

    public static boolean searchTooShort(String normalised) {
        return normalised != null && normalised.length() < MIN_SEARCH;
    }

    /**
     * A date range is fine when {@code from} is not after {@code to} and, when both are given, it covers at most
     * {@code maxDays} calendar days (both ends included). One open end is allowed: it is not a "period" to limit.
     */
    public static boolean rangeValid(LocalDate from, LocalDate to, int maxDays) {
        if (from == null || to == null) {
            return true;
        }
        return !from.isAfter(to) && ChronoUnit.DAYS.between(from, to) + 1 <= maxDays;
    }
}
