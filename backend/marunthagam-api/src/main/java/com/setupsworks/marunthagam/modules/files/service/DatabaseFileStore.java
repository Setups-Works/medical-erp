package com.setupsworks.marunthagam.modules.files.service;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.files.api.FileKind;
import com.setupsworks.marunthagam.modules.files.api.FileLinks;
import com.setupsworks.marunthagam.modules.files.api.FileStore;
import com.setupsworks.marunthagam.modules.files.api.StoredFileContent;
import com.setupsworks.marunthagam.modules.files.api.StoredFileInfo;
import com.setupsworks.marunthagam.modules.files.domain.FileSniffer;
import com.setupsworks.marunthagam.modules.files.repository.StoredFileStore;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link FileStore} and {@link FileLinks}: the row lives in {@code stored_file}, the bytes in the row (default) or, when
 * S3-compatible storage is configured, in the bucket under "<tenant id>/<file id>". The size is checked first (cheap),
 * then the content is sniffed; the stored content type is the sniffed one. Storing and issuing a link are audited (who,
 * which file, never its content). A file is written to the bucket before its row, so a failed insert can leave an
 * unreferenced object (never a row without bytes); clean-up of those is not built.
 */
@Service
class DatabaseFileStore implements FileStore, FileLinks {

    private final StoredFileStore store;
    private final FileProperties properties;
    private final S3Properties s3;
    private final Optional<ObjectStorage> objects;
    private final AuditRecorder audit;
    private final Clock clock;

    DatabaseFileStore(StoredFileStore store, FileProperties properties, S3Properties s3, Optional<ObjectStorage> objects,
            AuditRecorder audit, Clock clock) {
        this.store = store;
        this.properties = properties;
        this.s3 = s3;
        this.objects = objects;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    @Transactional
    public StoredFileInfo put(String purpose, String originalName, byte[] bytes, Set<FileKind> allowed, long maxBytes) {
        UUID tenantId = TenantContext.requireTenantId();
        long ceiling = objects.isPresent() ? s3.maxObjectBytes() : properties.maxInlineBytes();
        long limit = Math.min(maxBytes, ceiling);
        if (bytes.length > limit) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "FILES_TOO_LARGE",
                    "This file is too large. The limit is " + megabytes(limit) + ".");
        }
        FileKind kind = FileSniffer.sniff(bytes, properties.maxInflatedBytes()).filter(allowed::contains)
                .orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST, "FILES_TYPE_NOT_ALLOWED",
                        "This file isn't a type we accept here. " + describe(allowed)));
        String name = tidyName(originalName);
        String sha = sha256(bytes);
        UUID id = Uuids.v7();
        String key = null;
        if (objects.isPresent()) {
            key = tenantId + "/" + id;
            objects.get().put(key, bytes, kind.contentType());
        }
        store.insert(tenantId, new StoredFileStore.Row(id, purpose, name, kind.contentType(), bytes.length, sha,
                key == null ? bytes : null, key), TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.FILE, id, "Uploaded file " + name)
                .after(java.util.Map.of("purpose", purpose, "sizeBytes", bytes.length, "type", kind.name())));
        return new StoredFileInfo(id, purpose, name, kind, bytes.length, sha);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<StoredFileContent> get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return store.find(tenantId, id).flatMap(r -> bytesOf(r).map(bytes -> new StoredFileContent(
                new StoredFileInfo(r.id(), r.purpose(), r.originalName(), FileKind.ofContentType(r.contentType()),
                        r.sizeBytes(), r.sha256()), bytes)));
    }

    @Override
    @Transactional
    public Optional<URI> downloadLink(UUID id, Duration ttl) {
        if (ttl == null || ttl.isZero() || ttl.isNegative() || ttl.compareTo(MAX_TTL) > 0) {
            throw new IllegalArgumentException("A download link lasts between 1 second and " + MAX_TTL.toMinutes()
                    + " minutes.");
        }
        UUID tenantId = TenantContext.requireTenantId();
        Optional<StoredFileStore.Row> row = store.find(tenantId, id).filter(r -> r.storageKey() != null);
        if (row.isEmpty() || objects.isEmpty()) {
            return Optional.empty();
        }
        StoredFileStore.Row r = row.get();
        URI link = objects.get().presignGet(r.storageKey(), r.originalName(), ttl);
        audit.record(AuditEvent.of(AuditAction.EXPORT, AuditEntity.FILE, id, "Issued a download link for " + r.originalName())
                .after(java.util.Map.of("purpose", r.purpose(), "validSeconds", ttl.toSeconds())));
        return Optional.of(link);
    }

    /** Bytes from the row, or from the bucket; empty if the object has gone missing. */
    private Optional<byte[]> bytesOf(StoredFileStore.Row r) {
        if (r.storageKey() == null) {
            return Optional.ofNullable(r.content());
        }
        return objects.flatMap(o -> o.get(r.storageKey()));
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
