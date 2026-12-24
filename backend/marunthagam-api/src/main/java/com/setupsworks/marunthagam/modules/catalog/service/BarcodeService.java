package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.ItemsMerged;
import com.setupsworks.marunthagam.modules.catalog.domain.BarcodeRules;
import com.setupsworks.marunthagam.modules.catalog.repository.BarcodeStore;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Barcodes of a medicine (CAT-04): several per medicine, each one unique in the business, checked against GS1 (EAN-8,
 * UPC-A, EAN-13, GTIN-14) and generated for the pharmacy's own labels. Reading needs {@code catalog.item.view}, changing
 * needs {@code catalog.item.manage}. A barcode is removed for real (it is plain master data); every add and remove is
 * audited on the medicine, so it shows in the medicine's history.
 */
@Service
public class BarcodeService {

    public static final String MANAGE = ItemEditService.MANAGE;
    public static final String PRINT = "catalog.barcode.print";
    private static final int MIN_SEARCH = 2;
    private static final int GENERATE_ATTEMPTS = 5;
    private static final Map<String, String> KIND_LABELS = Map.of(
            BarcodeRules.EAN13, "EAN-13", BarcodeRules.EAN8, "EAN-8", BarcodeRules.UPCA, "UPC-A",
            BarcodeRules.GTIN14, "GTIN-14", BarcodeRules.INTERNAL, "Own label", BarcodeRules.OTHER, "Other");

    private final BarcodeStore barcodes;
    private final ItemStore items;
    private final BarcodeProperties properties;
    private final LabelProperties labels;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    BarcodeService(BarcodeStore barcodes, ItemStore items, BarcodeProperties properties, LabelProperties labels,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.barcodes = barcodes;
        this.items = items;
        this.properties = properties;
        this.labels = labels;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** A barcode and the medicine it finds. */
    public record BarcodeView(UUID id, String code, String kind, String kindLabel, UUID itemId, String itemName,
            String itemCode, boolean itemActive, Instant createdAt) {
    }

    public record BarcodePage(List<BarcodeView> items, int page, int size, long totalItems, int totalPages) {
    }

    /** One medicine's barcodes with the most it may carry. */
    public record ItemBarcodes(UUID itemId, String itemName, int max, List<BarcodeView> items) {
    }

    /** The kinds in the API order, for the filter on the Barcodes page. */
    public record KindOption(String code, String label) {
    }

    /** A label size the print screen offers, in millimetres. */
    public record LabelSize(String code, String label, String widthMm, String heightMm) {
    }

    /** A field a label can show. */
    public record LabelField(String code, String label, boolean defaultOn) {
    }

    /** What the label print screen offers: sizes, fields and the most labels in one job (all from configuration). */
    public record LabelOptions(List<LabelSize> sizes, List<LabelField> fields, int maxPerJob) {
    }

    /** The label print screen's options. Printing is only a read of data already on screen, so nothing is recorded. */
    public LabelOptions labelOptions() {
        permissions.require(PRINT);
        return new LabelOptions(
                labels.sizes().stream().map(s -> new LabelSize(s.code(), s.label(), s.widthMm().stripTrailingZeros().toPlainString(),
                        s.heightMm().stripTrailingZeros().toPlainString())).toList(),
                labels.fields().stream().map(f -> new LabelField(f.code(), f.label(), f.defaultOn())).toList(),
                labels.maxPerJob());
    }

    public List<KindOption> kinds() {
        return List.of(BarcodeRules.EAN13, BarcodeRules.EAN8, BarcodeRules.UPCA, BarcodeRules.GTIN14,
                BarcodeRules.INTERNAL, BarcodeRules.OTHER).stream()
                .map(k -> new KindOption(k, KIND_LABELS.get(k))).toList();
    }

    @Transactional(readOnly = true)
    public ItemBarcodes forItem(UUID itemId) {
        permissions.require(ItemListService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        ItemStore.Detail item = items.find(tenantId, itemId, false).orElseThrow(ItemEditService::notFound);
        return new ItemBarcodes(itemId, item.values().name(), properties.maxPerItem(),
                barcodes.forItem(tenantId, itemId).stream().map(BarcodeService::view).toList());
    }

    @Transactional(readOnly = true)
    public BarcodePage search(String q, String kind, int page, int size) {
        permissions.require(ItemListService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String text = q == null ? null : q.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
        if (text != null && text.isEmpty()) {
            text = null;
        }
        if (text != null && text.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        String kindCode = kind == null || kind.isBlank() ? null : kind.trim().toUpperCase(Locale.ROOT);
        if (kindCode != null && !KIND_LABELS.containsKey(kindCode)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_BARCODE_KIND_UNKNOWN",
                    "Choose a barcode type from the list.");
        }
        BarcodeStore.Page rows = barcodes.page(tenantId, text, kindCode, (int) Math.min((long) page * size, Integer.MAX_VALUE), size);
        return new BarcodePage(rows.rows().stream().map(BarcodeService::view).toList(), page, size, rows.total(),
                (int) Math.ceil(rows.total() / (double) size));
    }

    /** What a scan finds: the barcode and its medicine, or 404 CATALOG_BARCODE_NOT_FOUND. */
    @Transactional(readOnly = true)
    public BarcodeView lookup(String code) {
        permissions.require(ItemListService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String text = code == null ? "" : code.trim();
        return barcodes.byCode(tenantId, text).map(BarcodeService::view).orElseThrow(
                () -> new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_BARCODE_NOT_FOUND",
                        "No medicine has this barcode."));
    }

    @Transactional
    public BarcodeView add(UUID itemId, String rawCode) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        ItemStore.Detail item = items.find(tenantId, itemId, true).orElseThrow(ItemEditService::notFound);
        if (item.mergedIntoId() != null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_ITEM_MERGED", ItemMergeService.MERGED_MESSAGE);
        }
        return addTo(tenantId, itemId, item.values().name(), rawCode);
    }

    /** Adds a code to a medicine the caller already checked and locked (Add medicine uses it inside its own transaction). */
    BarcodeView addTo(UUID tenantId, UUID itemId, String itemName, String rawCode) {
        BarcodeRules.Parsed parsed = parse(rawCode);
        checkRoom(tenantId, itemId);
        if (barcodes.byCode(tenantId, parsed.code()).isPresent()) {
            throw taken(barcodes.byCode(tenantId, parsed.code()).get().itemName());
        }
        return insert(tenantId, itemId, itemName, parsed.code(), parsed.kind());
    }

    /** A new own-label EAN-13 (prefix 2) for the medicine, from the business's counter. */
    @Transactional
    public BarcodeView generate(UUID itemId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        ItemStore.Detail item = items.find(tenantId, itemId, true).orElseThrow(ItemEditService::notFound);
        if (item.mergedIntoId() != null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_ITEM_MERGED", ItemMergeService.MERGED_MESSAGE);
        }
        return generateFor(tenantId, itemId, item.values().name());
    }

    BarcodeView generateFor(UUID tenantId, UUID itemId, String itemName) {
        checkRoom(tenantId, itemId);
        for (int attempt = 0; attempt < GENERATE_ATTEMPTS; attempt++) {
            String code = BarcodeRules.internalCode(barcodes.nextInternalNumber(tenantId, clock.instant()));
            // Someone may have typed a 2… code by hand: skip to the next number instead of failing.
            if (barcodes.byCode(tenantId, code).isEmpty()) {
                return insert(tenantId, itemId, itemName, code, BarcodeRules.INTERNAL);
            }
        }
        throw new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_BARCODE_GENERATE_FAILED",
                "Couldn't make a new barcode just now. Try again.");
    }

    @Transactional
    public void remove(UUID itemId, UUID barcodeId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        ItemStore.Detail item = items.find(tenantId, itemId, true).orElseThrow(ItemEditService::notFound);
        BarcodeStore.Row row = barcodes.find(tenantId, barcodeId).filter(b -> b.itemId().equals(itemId)).orElseThrow(
                () -> new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_BARCODE_NOT_FOUND",
                        "This barcode doesn't exist."));
        barcodes.delete(tenantId, barcodeId);
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.ITEM, itemId,
                "Removed barcode " + row.code() + " from " + item.values().name()).before(Map.of("barcode", row.code())));
    }

    /**
     * A merged-away medicine's barcodes go to the survivor in the merge's own transaction (the rule on {@code ItemsMerged}),
     * so a scan finds the survivor and the old codes stay unique.
     */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    void onItemsMerged(ItemsMerged merged) {
        int moved = barcodes.moveAll(merged.tenantId(), merged.mergedId(), merged.keepId(),
                TenantContext.userId().orElse(null), clock.instant());
        if (moved > 0) {
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM, merged.keepId(),
                    "Took over " + moved + " barcode" + (moved == 1 ? "" : "s") + " from a merged medicine")
                    .after(Map.of("barcodesMoved", moved)));
        }
    }

    private BarcodeView insert(UUID tenantId, UUID itemId, String itemName, String code, String kind) {
        UUID id = Uuids.v7();
        Instant now = clock.instant();
        try {
            barcodes.insert(tenantId, id, itemId, code, kind, TenantContext.userId().orElse(null), now);
        } catch (DuplicateKeyException e) {
            // Another save took the code between the check and the insert (the transaction is spoilt, so no lookup here).
            throw taken("another medicine");
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM, itemId,
                "Added barcode " + code + " to " + itemName).after(Map.of("barcode", code)));
        return new BarcodeView(id, code, kind, KIND_LABELS.get(kind), itemId, itemName, null, true, now);
    }

    private void checkRoom(UUID tenantId, UUID itemId) {
        if (barcodes.countForItem(tenantId, itemId) >= properties.maxPerItem()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_BARCODE_LIMIT",
                    "A medicine can have up to " + properties.maxPerItem() + " barcodes. Remove one first.");
        }
    }

    static BarcodeRules.Parsed parse(String raw) {
        try {
            return BarcodeRules.parse(raw);
        } catch (BarcodeRules.Invalid e) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "CATALOG_BARCODE_INVALID", e.getMessage());
        }
    }

    private static MarunthagamException taken(String itemName) {
        return new MarunthagamException(HttpStatus.CONFLICT, "CATALOG_DUPLICATE_BARCODE",
                "This barcode is already on " + itemName + ".");
    }

    static String kindLabel(String kind) {
        return KIND_LABELS.getOrDefault(kind, kind);
    }

    private static BarcodeView view(BarcodeStore.Row r) {
        return new BarcodeView(r.id(), r.code(), r.kind(), KIND_LABELS.get(r.kind()), r.itemId(), r.itemName(),
                r.itemCode(), r.itemActive(), r.createdAt());
    }
}
