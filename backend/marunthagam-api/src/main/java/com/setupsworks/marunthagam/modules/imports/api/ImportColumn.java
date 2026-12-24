package com.setupsworks.marunthagam.modules.imports.api;

/**
 * One column of an import file. {@code key} is the stable name (API field name); the file's header may use the key or
 * the {@code label}, in any case (spaces and punctuation are ignored when matching). {@code help} and {@code example}
 * fill the template and the screen's column guide.
 */
public record ImportColumn(String key, String label, boolean required, String help, String example) {
}
