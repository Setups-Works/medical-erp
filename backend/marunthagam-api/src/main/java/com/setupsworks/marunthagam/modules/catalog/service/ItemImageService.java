package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemImageStore;
import com.setupsworks.marunthagam.modules.files.api.FileKind;
import com.setupsworks.marunthagam.modules.files.api.FileStore;
import com.setupsworks.marunthagam.modules.files.api.StoredFileContent;
import com.setupsworks.marunthagam.modules.files.api.StoredFileInfo;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Photos of a medicine (CAT-13): up to {@code meno.catalog.images.max-per-item} JPEG or PNG files of at most
 * {@code max-bytes} each, kept in the files module (the type is found from the bytes, never the name). Looking needs
 * {@code catalog.item.view}; adding and removing need {@code catalog.item.manage}. Both are audited on the medicine.
 * A removed photo leaves the medicine at once; its stored bytes stay until the files module can delete objects.
 */
@Service
public class ItemImageService {

    static final String VIEW = "catalog.item.view";
    private static final Set<FileKind> KINDS = Set.of(FileKind.JPEG, FileKind.PNG);
    private static final String PURPOSE = "ITEM_IMAGE";

    private final ItemImageStore store;
    private final com.setupsworks.marunthagam.modules.catalog.repository.ItemStore items;
    private final FileStore files;
    private final ItemImageProperties properties;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    ItemImageService(ItemImageStore store, com.setupsworks.marunthagam.modules.catalog.repository.ItemStore items,
            FileStore files, ItemImageProperties properties, PermissionChecker permissions, AuditRecorder audit,
            Clock clock) {
        this.store = store;
        this.items = items;
        this.files = files;
        this.properties = properties;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record Image(UUID id, int position, String name, String contentType, long sizeBytes) {
    }

    /** What the screen needs to say the limits before a file is picked. */
    public record Images(List<Image> images, int maxPerItem, long maxBytes) {
    }

    public record ImageContent(String contentType, byte[] bytes) {
    }

    @Transactional(readOnly = true)
    public Images list(UUID itemId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        items.find(tenantId, itemId, false).orElseThrow(ItemImageService::itemNotFound);
        return new Images(store.list(tenantId, itemId).stream().map(ItemImageService::view).toList(),
                properties.maxPerItem(), properties.maxBytes());
    }

    @Transactional
    public Image add(UUID itemId, String originalName, byte[] bytes) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        var item = items.find(tenantId, itemId, false).orElseThrow(ItemImageService::itemNotFound);
        if (!store.lockItem(tenantId, itemId)) {
            throw itemNotFound();
        }
        if (store.list(tenantId, itemId).size() >= properties.maxPerItem()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_IMAGE_LIMIT",
                    "A medicine can have up to " + properties.maxPerItem() + " photos. Remove one first.");
        }
        StoredFileInfo file = files.put(PURPOSE, originalName, bytes, KINDS, properties.maxBytes());
        UUID id = store.insert(tenantId, itemId, file.id(), file.originalName(), file.kind().contentType(),
                file.sizeBytes(), TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM, itemId,
                "Added a photo to " + item.values().name()).after(Map.of("photo", file.originalName())));
        return view(store.find(tenantId, itemId, id).orElseThrow(ItemImageService::imageNotFound));
    }

    @Transactional
    public void remove(UUID itemId, UUID imageId) {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        var item = items.find(tenantId, itemId, false).orElseThrow(ItemImageService::itemNotFound);
        ItemImageStore.Row row = store.find(tenantId, itemId, imageId).orElseThrow(ItemImageService::imageNotFound);
        store.delete(tenantId, itemId, imageId);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM, itemId,
                "Removed a photo from " + item.values().name()).before(Map.of("photo", row.originalName())));
    }

    @Transactional(readOnly = true)
    public ImageContent content(UUID itemId, UUID imageId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        ItemImageStore.Row row = store.find(tenantId, itemId, imageId).orElseThrow(ItemImageService::imageNotFound);
        Optional<StoredFileContent> file = files.get(row.fileId());
        StoredFileContent content = file.orElseThrow(ItemImageService::imageNotFound);
        return new ImageContent(row.contentType(), content.bytes());
    }

    private static Image view(ItemImageStore.Row r) {
        return new Image(r.id(), r.position(), r.originalName(), r.contentType(), r.sizeBytes());
    }

    private static MarunthagamException itemNotFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
    }

    private static MarunthagamException imageNotFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_IMAGE_NOT_FOUND", "This photo doesn't exist.");
    }
}
