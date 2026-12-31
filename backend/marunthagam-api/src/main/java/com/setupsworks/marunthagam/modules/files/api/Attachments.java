package com.setupsworks.marunthagam.modules.files.api;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Files attached to any document or master (PLT-24). The owning module checks that the owner exists and that the person
 * may see or change it, then calls this; every call is for the signed-in tenant, so another tenant's attachment is
 * simply absent. Attaching is audited; nothing is deleted by age (retention, ADM-09, is not built).
 */
public interface Attachments {

    record Attached(UUID id, String ownerType, UUID ownerId, String label, LocalDate retainUntil, StoredFileInfo file) {
    }

    /**
     * Scans (when a scanner is configured), stores and links a file.
     *
     * @param ownerType UPPER_SNAKE_CASE, for example {@code PURCHASE_INVOICE}
     * @param retainUntil the day before which it cannot be removed (the business's retention setting), or null
     * @throws com.setupsworks.marunthagam.common.error.MarunthagamException FILES_TOO_LARGE, FILES_TYPE_NOT_ALLOWED, FILES_INFECTED
     */
    Attached add(String ownerType, UUID ownerId, String label, String originalName, byte[] bytes, Set<FileKind> allowed,
            long maxBytes, LocalDate retainUntil);

    List<Attached> list(String ownerType, UUID ownerId);

    /** The attachment's file with its bytes; empty when it is not this tenant's or not of this owner. */
    Optional<StoredFileContent> open(String ownerType, UUID ownerId, UUID attachmentId);

    /**
     * Unlinks it; the stored file stays for the audit trail. False when there was none.
     *
     * @param legalHold the business's legal hold: nothing may be removed while it is on
     * @throws com.setupsworks.marunthagam.common.error.MarunthagamException 409 FILES_RETENTION_ACTIVE
     */
    boolean remove(String ownerType, UUID ownerId, UUID attachmentId, boolean legalHold);
}
