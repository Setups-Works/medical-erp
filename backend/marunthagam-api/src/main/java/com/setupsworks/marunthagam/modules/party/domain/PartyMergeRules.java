package com.setupsworks.marunthagam.modules.party.domain;

import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * The pure rules of Party merge (PTY-31). All are the builder's choice, Prakalya to confirm (party AGENTS.md).
 * No database, no Spring: the service loads the facts and asks here.
 */
public final class PartyMergeRules {

    /** The party types that can be merged. A doctor is a different master and is never merged here. */
    public static final Set<String> KINDS = Set.of("SUPPLIER", "CUSTOMER", "RETAILER");

    private PartyMergeRules() {
    }

    /** SUPPLIER, CUSTOMER or RETAILER (any case, trimmed), or null for anything else. */
    public static String kind(String text) {
        if (text == null) {
            return null;
        }
        String k = text.trim().toUpperCase(Locale.ROOT);
        return KINDS.contains(k) ? k : null;
    }

    /** Only two parties of exactly the same type are merged (a supplier is never merged into a customer). */
    public static boolean sameKind(String keepType, String mergeType) {
        return keepType != null && keepType.equals(mergeType);
    }

    /**
     * Both have a GSTIN and the two differ (ignoring case and spaces): that is probably two different businesses, so
     * the owner has to say so explicitly. One without a GSTIN, or the same GSTIN, is not a difference.
     */
    public static boolean gstinDiffers(String keepGstin, String mergeGstin) {
        String a = clean(keepGstin);
        String b = clean(mergeGstin);
        return a != null && b != null && !a.equals(b);
    }

    /** Whether two displayed values differ (null and blank are the same: "not set"); text compared ignoring case. */
    public static boolean valuesDiffer(String keepValue, String mergeValue) {
        return !Objects.equals(normal(keepValue), normal(mergeValue));
    }

    private static String clean(String s) {
        return s == null || s.isBlank() ? null : s.replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    }

    private static String normal(String s) {
        return s == null || s.isBlank() ? null : s.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
