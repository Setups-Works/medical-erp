package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemImage;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemImageContent;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemImageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemImagesResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.ItemMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemImageRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.modules.files.api.FileKind;
import com.setupsworks.marunthagam.modules.files.api.FileStore;
import com.setupsworks.marunthagam.modules.files.api.StoredFileInfo;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Photos of a medicine (CAT-13): up to {@code meno.catalog.images.max-per-item} JPEG or PNG files of at most
 * {@code max-bytes} each, kept in the files module (the type is found from the bytes, never the name). The controller
 * checks the permissions. Adding and removing are audited on the medicine. A removed photo leaves the medicine at once;
 * its stored bytes stay until the files module can delete objects.
 */
@Service
public class ItemImageService {

    private static final Set<FileKind> KINDS = Set.of(FileKind.JPEG, FileKind.PNG);
    private static final String PURPOSE = "ITEM_IMAGE";

    private final ItemImageRepository images;
    private final ItemRepository items;
    private final FileStore files;
    private final ItemImageProperties properties;
    private final ItemMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    ItemImageService(ItemImageRepository images, ItemRepository items, FileStore files,
            ItemImageProperties properties, ItemMapper mapper, AuditRecorder audit, Clock clock) {
        this.images = images;
        this.items = items;
        this.files = files;
        this.properties = properties;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ItemImagesResponse list(UUID itemId) {
        UUID tenantId = TenantContext.requireTenantId();
        if (!items.existsByTenantIdAndId(tenantId, itemId)) {
            throw ItemTexts.notFound();
        }
        return new ItemImagesResponse(images.findByTenantIdAndItemIdOrderByPlace(tenantId, itemId).stream()
                .map(mapper::toImage).toList(), properties.maxPerItem(), properties.maxBytes());
    }

    /** Goes after the last photo. The medicine is locked, so two uploads can't take the same place. */
    @Transactional
    public ItemImageResponse add(UUID itemId, String originalName, byte[] bytes) {
        UUID tenantId = TenantContext.requireTenantId();
        Item item = items.findForUpdate(tenantId, itemId).orElseThrow(ItemTexts::notFound);
        List<ItemImage> now = images.findByTenantIdAndItemIdOrderByPlace(tenantId, itemId);
        if (now.size() >= properties.maxPerItem()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "CATALOG_IMAGE_LIMIT",
                    "A medicine can have up to " + properties.maxPerItem() + " photos. Remove one first.");
        }
        StoredFileInfo file = files.put(PURPOSE, originalName, bytes, KINDS, properties.maxBytes());
        int place = now.isEmpty() ? 1 : now.get(now.size() - 1).getPlace() + 1;
        ItemImage image = images.saveAndFlush(new ItemImage(item, file.id(), place, file.originalName(),
                file.kind().contentType(), file.sizeBytes(), TenantContext.userId().orElse(null), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM, itemId, "Added a photo to " + item.getName())
                .after(Map.of("photo", file.originalName())));
        return mapper.toImage(image);
    }

    @Transactional
    public void remove(UUID itemId, UUID imageId) {
        UUID tenantId = TenantContext.requireTenantId();
        Item item = items.findByTenantIdAndId(tenantId, itemId).orElseThrow(ItemTexts::notFound);
        ItemImage image = images.findByTenantIdAndItemIdAndId(tenantId, itemId, imageId)
                .orElseThrow(ItemImageService::imageNotFound);
        images.delete(image);
        images.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM, itemId,
                "Removed a photo from " + item.getName()).before(Map.of("photo", image.getOriginalName())));
    }

    @Transactional(readOnly = true)
    public ItemImageContent content(UUID itemId, UUID imageId) {
        ItemImage image = images.findByTenantIdAndItemIdAndId(TenantContext.requireTenantId(), itemId, imageId)
                .orElseThrow(ItemImageService::imageNotFound);
        return files.get(image.getFileId()).map(f -> new ItemImageContent(image.getContentType(), f.bytes()))
                .orElseThrow(ItemImageService::imageNotFound);
    }

    private static MarunthagamException imageNotFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "CATALOG_IMAGE_NOT_FOUND", "This photo doesn't exist.");
    }
}
