package com.setupsworks.marunthagam.modules.files.api;

import java.util.UUID;

/** What the store knows about a file (not its bytes). {@code kind} was decided from the content, not the name. */
public record StoredFileInfo(UUID id, String purpose, String originalName, FileKind kind, long sizeBytes,
        String sha256) {
}
