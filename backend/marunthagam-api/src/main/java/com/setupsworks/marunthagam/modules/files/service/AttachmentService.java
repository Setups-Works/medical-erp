package com.setupsworks.marunthagam.modules.files.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.files.api.Attachments;
import com.setupsworks.marunthagam.modules.files.api.FileKind;
import com.setupsworks.marunthagam.modules.files.api.FileStore;
import com.setupsworks.marunthagam.modules.files.api.StoredFileContent;
import com.setupsworks.marunthagam.modules.files.repository.AttachmentStore;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link Attachments}: scan, store through {@link FileStore}, link in {@code document_attachment}, audit. */
@Service
class AttachmentService implements Attachments {

    private static final String PURPOSE = "ATTACHMENT";

    private final AttachmentStore links;
    private final FileStore files;
    private final ClamAvProperties clam;
    private final AuditRecorder audit;
    private final Clock clock;

    AttachmentService(AttachmentStore links, FileStore files, ClamAvProperties clam, AuditRecorder audit, Clock clock) {
        this.links = links;
        this.files = files;
        this.clam = clam;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Attached add(String ownerType, UUID ownerId, String label, String originalName, byte[] bytes,
            Set<FileKind> allowed, long maxBytes, LocalDate retainUntil) {
        UUID tenantId = TenantContext.requireTenantId();
        String tidy = label == null || label.isBlank() ? null : label.trim();
        if (tidy != null && tidy.length() > 80) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "FILES_LABEL_TOO_LONG",
                    "Keep the label under 80 characters.");
        }
        if (clam.enabled() && bytes.length > 0) {
            var verdict = new VirusScanner(clam.host(), clam.port(), clam.timeoutMs()).scan(bytes);
            if (verdict == VirusScanner.Verdict.INFECTED) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "FILES_INFECTED",
                        "This file was stopped by the virus check and was not saved.");
            }
            if (verdict == VirusScanner.Verdict.UNAVAILABLE) {
                throw new MarunthagamException(HttpStatus.SERVICE_UNAVAILABLE, "FILES_SCAN_UNAVAILABLE",
                        "The virus check isn't answering, so the file wasn't saved. Try again in a moment.");
            }
        }
        var info = files.put(PURPOSE, originalName, bytes, allowed, maxBytes);
        UUID id = Uuids.v7();
        links.insert(tenantId, new AttachmentStore.Row(id, ownerType, ownerId, info.id(), tidy, retainUntil),
                TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.FILE, id, "Attached " + info.originalName())
                .after(Map.of("ownerType", ownerType, "ownerId", ownerId.toString(), "fileId", info.id().toString())));
        return new Attached(id, ownerType, ownerId, tidy, retainUntil, info);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Attached> list(String ownerType, UUID ownerId) {
        UUID tenantId = TenantContext.requireTenantId();
        return links.forOwner(tenantId, ownerType, ownerId).stream().flatMap(r -> files.get(r.fileId()).stream()
                .map(f -> new Attached(r.id(), r.ownerType(), r.ownerId(), r.label(), r.retainUntil(), f.info()))).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<StoredFileContent> open(String ownerType, UUID ownerId, UUID attachmentId) {
        UUID tenantId = TenantContext.requireTenantId();
        return links.find(tenantId, ownerType, ownerId, attachmentId).flatMap(r -> files.get(r.fileId()));
    }

    @Override
    @Transactional
    public boolean remove(String ownerType, UUID ownerId, UUID attachmentId, boolean legalHold) {
        UUID tenantId = TenantContext.requireTenantId();
        var found = links.find(tenantId, ownerType, ownerId, attachmentId);
        if (found.isEmpty()) {
            return false;
        }
        LocalDate today = LocalDate.now(clock.withZone(ZoneId.of("Asia/Kolkata")));
        if (legalHold || (found.get().retainUntil() != null && found.get().retainUntil().isAfter(today))) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "FILES_RETENTION_ACTIVE", legalHold
                    ? "A legal hold is on, so no attachment can be removed."
                    : "This attachment must be kept until " + found.get().retainUntil() + ".");
        }
        if (!links.delete(tenantId, attachmentId)) {
            return false;
        }
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.FILE, attachmentId, "Removed an attachment")
                .before(Map.of("ownerType", ownerType, "ownerId", ownerId.toString(), "fileId",
                        found.get().fileId().toString())));
        return true;
    }
}
