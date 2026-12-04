package com.setupsworks.meno.modules.imports.api;

import java.util.Map;

/**
 * One data row. {@code rowNumber} is the line of the file (header = 1). {@code values} holds every column of the
 * handler's list by key, trimmed; a column the file doesn't have, or an empty cell, is an empty string.
 */
public record ImportRow(int rowNumber, Map<String, String> values) {

    /** The trimmed text of a column, or null when it is empty. */
    public String text(String key) {
        String v = values.get(key);
        return v == null || v.isBlank() ? null : v.trim();
    }
}
