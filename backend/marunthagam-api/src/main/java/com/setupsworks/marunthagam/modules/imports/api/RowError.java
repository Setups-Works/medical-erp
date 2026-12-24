package com.setupsworks.marunthagam.modules.imports.api;

/** One problem with a row: the column key it is about (null for the whole row), a stable code and a friendly message. */
public record RowError(String field, String code, String message) {
}
