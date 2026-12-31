package com.setupsworks.marunthagam.modules.files.api;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Keeps the files a tenant uploads. Today the bytes are in the database ({@code stored_file.content}, files up to
 * {@code meno.files.max-inline-bytes}); object storage (MinIO / Azure Blob) can replace that behind this interface
 * without changing a caller. Every call is for the signed-in tenant (RLS); another tenant's file is simply absent.
 */
public interface FileStore {

    /**
     * Checks and stores a file in the caller's transaction.
     *
     * @param purpose what it is for, UPPER_SNAKE_CASE (for example {@code IMPORT})
     * @param originalName the name the person's file had (shown back to them, never used as a path)
     * @param allowed the kinds this caller accepts; the kind is found from the bytes
     * @param maxBytes the caller's size limit (the store's own ceiling applies too)
     * @throws com.setupsworks.marunthagam.common.error.MarunthagamException 400 FILES_TOO_LARGE or FILES_TYPE_NOT_ALLOWED
     */
    StoredFileInfo put(String purpose, String originalName, byte[] bytes, Set<FileKind> allowed, long maxBytes);

    /** The file with its bytes; empty when there is none with this id for this tenant. */
    Optional<StoredFileContent> get(UUID id);
}
