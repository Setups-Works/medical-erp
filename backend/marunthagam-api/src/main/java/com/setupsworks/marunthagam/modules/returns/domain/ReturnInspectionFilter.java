package com.setupsworks.marunthagam.modules.returns.domain;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * Which lines the inspection worklist shows. PENDING (the default) = lines of DRAFT returns not inspected yet;
 * INSPECTED = lines with a result, whatever the return's status; ALL = both. A posted or cancelled return's lines
 * appear only once inspected, read only.
 */
public enum ReturnInspectionFilter {
    PENDING, INSPECTED, ALL;

    public static Optional<ReturnInspectionFilter> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        String t = text.trim().toUpperCase(Locale.ROOT);
        return Arrays.stream(values()).filter(s -> s.name().equals(t)).findFirst();
    }
}
