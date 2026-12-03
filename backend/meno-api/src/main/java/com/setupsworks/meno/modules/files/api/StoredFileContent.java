package com.setupsworks.meno.modules.files.api;

/** A stored file with its bytes. */
public record StoredFileContent(StoredFileInfo info, byte[] bytes) {
}
