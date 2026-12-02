package com.setupsworks.meno.modules.files.service;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.common.persistence.Uuids;
import com.setupsworks.meno.modules.audit.api.AuditAction;
import com.setupsworks.meno.modules.audit.api.AuditEntity;
import com.setupsworks.meno.modules.audit.api.AuditEvent;
import com.setupsworks.meno.modules.audit.api.AuditRecorder;
import com.setupsworks.meno.modules.files.api.FileKind;
import com.setupsworks.meno.modules.files.api.FileStore;
import com.setupsworks.meno.modules.files.api.StoredFileContent;
import com.setupsworks.meno.modules.files.api.StoredFileInfo;
import com.setupsworks.meno.modules.files.domain.FileSniffer;
import com.setupsworks.meno.modules.files.repository.StoredFileStore;
import com.setupsworks.meno.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link FileStore} that keeps the bytes in {@code stored_file}. The size is checked first (cheap), then the content is
 * sniffed; the stored content type is the sniffed one. Storing is audited (who uploaded which file, never its content).
 */
@Service
class DatabaseFileStore implements FileStore {

    private final StoredFileStore store;
    private final FileProperties properties;
    private final AuditRecorder audit;
    private final Clock clock;

    DatabaseFileStore(StoredFileStore store, FileProperties properties, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.properties = properties;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    @Transactional
    public StoredFileInfo put(String purpose, String originalName, byte[] bytes, Set<FileKind> allowed, long maxBytes) {
        UUID tenantId = TenantContext.requireTenantId();
        long limit = Math.min(maxBytes, properties.maxInlineBytes());
        if (bytes.length > limit) {
            throw new MenoException(HttpStatus.BAD_REQUEST, "FILES_TOO_LARGE",
                    "This file is too large. The limit is " + megabytes(limit) + ".");
        }
        FileKind kind = FileSniffer.sniff(bytes, properties.maxInflatedBytes()).filter(allowed::contains)
                .orElseThrow(() -> new MenoException(HttpStatus.BAD_REQUEST, "FILES_TYPE_NOT_ALLOWED",
                        "This file isn't a type we accept here. " + describe(allowed)));
        String name = tidyName(originalName);
        String sha = sha256(bytes);
        UUID id = Uuids.v7();
        store.insert(tenantId, new StoredFileStore.Row(id, purpose, name, kind.contentType(), bytes.length, sha, bytes),
                TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.FILE, id, "Uploaded file " + name)
                .after(java.util.Map.of("purpose", purpose, "sizeBytes", bytes.length, "type", kind.name())));
        return new StoredFileInfo(id, purpose, name, kind, bytes.length, sha);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<StoredFileContent> get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return store.find(tenantId, id).map(r -> new StoredFileContent(new StoredFileInfo(r.id(), r.purpose(),
                r.originalName(), FileKind.ofContentType(r.contentType()), r.sizeBytes(), r.sha256()), r.content()));
    }

    /** The name is only shown back to the person: no path parts, no control characters, at most 255 characters. */
    static String tidyName(String originalName) {
        String name = originalName == null ? "" : originalName;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = name.replaceAll("\\p{Cntrl}", "").trim();
        if (name.isEmpty()) {
            name = "upload";
        }
        return name.length() > 255 ? name.substring(0, 255) : name;
    }

    private static String describe(Set<FileKind> allowed) {
        return allowed.contains(FileKind.XLSX) && allowed.contains(FileKind.CSV)
                ? "Upload a CSV (UTF-8) or an Excel .xlsx file."
                : "Upload a " + allowed.stream().map(Enum::name).sorted().toList() + " file.";
    }

    private static String megabytes(long bytes) {
        long mb = bytes / (1024 * 1024);
        return mb >= 1 ? mb + " MB" : bytes / 1024 + " KB";
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is part of every Java runtime", e);
        }
    }
}
