package com.setupsworks.marunthagam.modules.imports.api;

/**
 * A value that must not repeat inside one file (a medicine code, say). {@code field} is the column to blame and
 * {@code key} the normalised value; two rows with the same key (and field) are duplicates and the later one is an error.
 */
public record DuplicateKey(String field, String key) {
}
