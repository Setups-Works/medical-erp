package com.setupsworks.marunthagam.modules.catalog.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A photo of a medicine (CAT-13): which stored file it is and its place, 1 being the main photo. Never edited. */
@Entity
@Table(name = "item_image")
public class ItemImage extends TenantScopedEntity {

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    @Column(name = "file_id", nullable = false, updatable = false)
    private UUID fileId;

    @Column(name = "position", nullable = false)
    private int place;

    @Column(name = "original_name", nullable = false)
    private String originalName;

    @Column(name = "content_type", nullable = false)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    protected ItemImage() {
    }

    public ItemImage(Item item, UUID fileId, int place, String originalName, String contentType, long sizeBytes,
            UUID by, Instant now) {
        super(item.getTenantId(), by, now);
        this.itemId = item.getId();
        this.fileId = fileId;
        this.place = place;
        this.originalName = originalName;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
    }

    public UUID getFileId() {
        return fileId;
    }

    public int getPlace() {
        return place;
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
}
