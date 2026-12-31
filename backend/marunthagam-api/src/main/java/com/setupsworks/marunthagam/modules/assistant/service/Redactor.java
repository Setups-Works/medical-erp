package com.setupsworks.marunthagam.modules.assistant.service;

import java.util.Collection;
import java.util.Comparator;
import java.util.regex.Pattern;

/**
 * AIA-08: strips personal data before anything is stored or leaves Marunthagam: email addresses, Indian mobile numbers, Aadhaar-like
 * (12 digits) and ABHA-like (14 digits) numbers, GSTIN, PAN, and the names it is given (patients and doctors always; other
 * parties unless the owner allows them). A 13-digit barcode is left alone.
 */
public final class Redactor {

    private static final Pattern EMAIL = Pattern.compile("[\\p{L}0-9._%+-]+@[\\p{L}0-9.-]+\\.[\\p{L}]{2,}");
    private static final Pattern GSTIN = Pattern.compile("(?i)\\b\\d{2}[A-Z]{5}\\d{4}[A-Z][0-9A-Z]Z[0-9A-Z]\\b");
    private static final Pattern PAN = Pattern.compile("(?i)\\b[A-Z]{5}\\d{4}[A-Z]\\b");
    private static final Pattern ABHA = Pattern.compile("(?<!\\d)\\d{2}[- ]?\\d{4}[- ]?\\d{4}[- ]?\\d{4}(?!\\d)");
    private static final Pattern AADHAAR = Pattern.compile("(?<!\\d)\\d{4}[- ]?\\d{4}[- ]?\\d{4}(?!\\d)");
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(?:\\+?91[- ]?)?[6-9]\\d{4}[- ]?\\d{5}(?!\\d)");

    private Redactor() {
    }

    public static String redact(String text, Collection<String> names) {
        if (text == null) {
            return null;
        }
        String out = EMAIL.matcher(text).replaceAll("[email]");
        out = GSTIN.matcher(out).replaceAll("[gstin]");
        out = PAN.matcher(out).replaceAll("[pan]");
        out = ABHA.matcher(out).replaceAll("[id number]");
        out = AADHAAR.matcher(out).replaceAll("[id number]");
        out = PHONE.matcher(out).replaceAll("[phone]");
        // Longest first, so "Ravi Kumar" goes before "Ravi".
        for (String name : names.stream().filter(n -> n != null && n.trim().length() >= 3).sorted(Comparator.comparingInt(String::length).reversed()).toList()) {
            out = Pattern.compile("(?iu)(?<![\\p{L}\\p{N}])" + Pattern.quote(name.trim()) + "(?![\\p{L}\\p{N}])").matcher(out).replaceAll("[name]");
        }
        return out;
    }
}
