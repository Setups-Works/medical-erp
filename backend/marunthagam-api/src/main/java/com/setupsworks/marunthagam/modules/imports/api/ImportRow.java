package com.setupsworks.marunthagam.modules.imports.api;

import java.util.Map;

/**
 * One data row. {@code rowNumber} is the line of the file (header = 1). {@code values} holds every column of the
 * handler's list by key, trimmed; a column the file doesn't have, or an empty cell, is an empty string.
 */
public record ImportRow(int rowNumber, Map<String, String> values, boolean createMissing) {

    /** A row of a job that may not create missing masters. */
    public ImportRow(int rowNumber, Map<String, String> values) {
        this(rowNumber, values, false);
    }

    public ImportRow withCreateMissing(boolean may) {
        return new ImportRow(rowNumber, values, may);
    }

    /** The trimmed text of a column, or null when it is empty. */
    public String text(String key) {
        String v = values.get(key);
        return v == null || v.isBlank() ? null : v.trim();
    }
}
