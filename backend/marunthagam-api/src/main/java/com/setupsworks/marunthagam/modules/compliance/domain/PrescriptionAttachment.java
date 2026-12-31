package com.setupsworks.marunthagam.modules.compliance.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A scanned prescription. The file is sealed like the patient's name, for this record only. */
@Entity
@Table(name = "prescription_attachment")
public class PrescriptionAttachment extends TenantScopedEntity {

    @Column(name = "prescription_id", nullable = false, updatable = false)
    private UUID prescriptionId;

    /** A fixed name per file type, never the uploaded one: that could name the patient. */
    @Column(name = "original_name", nullable = false, updatable = false)
    private String originalName;

    @Column(name = "content_type", nullable = false, updatable = false)
    private String contentType;

    @Column(name = "size_bytes", nullable = false, updatable = false)
    private long sizeBytes;

    /** Of the file before it was sealed, to prove on download that nothing changed. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, updatable = false, length = 64)
    private String sha256;

    @Embedded
    @AttributeOverride(name = "ciphertext", column = @Column(name = "content_ciphertext", nullable = false))
    @AttributeOverride(name = "nonce", column = @Column(name = "content_nonce", nullable = false))
    @AttributeOverride(name = "wrappedKey", column = @Column(name = "wrapped_data_key", nullable = false))
    @AttributeOverride(name = "keyId", column = @Column(name = "wrapping_key_id", nullable = false))
    private SealedText content;

    protected PrescriptionAttachment() {
    }

    /** Seal the file for {@link #getId()} and {@link #keep} it before saving. */
    public PrescriptionAttachment(UUID tenantId, UUID prescriptionId, String originalName, String contentType,
            long sizeBytes, String sha256, UUID by, Instant now) {
        super(tenantId, by, now);
        this.prescriptionId = prescriptionId;
        this.originalName = originalName;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.sha256 = sha256;
    }

    public void keep(SealedText sealed) {
        this.content = sealed;
    }

    public UUID getPrescriptionId() {
        return prescriptionId;
    }

    public String getOriginalName() {
        return originalName;
    }

    public String getContentType() {
        return contentType;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public String getSha256() {
        return sha256;
    }

    public SealedText getContent() {
        return content;
    }
}
