package com.setupsworks.marunthagam.modules.catalog.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.ItemsMerged;
import com.setupsworks.marunthagam.modules.catalog.domain.Barcode;
import com.setupsworks.marunthagam.modules.catalog.domain.BarcodeRules;
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.dto.request.CreateBarcodeRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BarcodeKindResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BarcodePageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.BarcodeResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemBarcodesResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.LabelOptionsResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.BarcodeMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.BarcodeRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.BarcodeSpecifications;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Barcodes of a medicine (CAT-04): several per medicine, each one unique in the business, checked against GS1 (EAN-8,
 * UPC-A, EAN-13, GTIN-14) and generated for the pharmacy's own labels. The controllers check the permission. A barcode is
 * removed for real (it is plain master data); every add and remove is audited on the medicine, so it shows in the
 * medicine's history.
 */
@Service
public class BarcodeService {

    private static final int MIN_SEARCH = 2;
    private static final int GENERATE_ATTEMPTS = 5;
    private static final String CODE_INDEX = "ux_barcode_tenant_code";
    /** In the API's order. */
    private static final List<BarcodeKindResponse> KINDS = List.of(
            new BarcodeKindResponse(BarcodeRules.EAN13, "EAN-13"), new BarcodeKindResponse(BarcodeRules.EAN8, "EAN-8"),
            new BarcodeKindResponse(BarcodeRules.UPCA, "UPC-A"), new BarcodeKindResponse(BarcodeRules.GTIN14, "GTIN-14"),
            new BarcodeKindResponse(BarcodeRules.INTERNAL, "Own label"),
            new BarcodeKindResponse(BarcodeRules.OTHER, "Other"));

    private final BarcodeRepository barcodes;
    private final ItemRepository items;
    private final BarcodeProperties properties;
    private final LabelProperties labels;
    private final BarcodeMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    BarcodeService(BarcodeRepository barcodes, ItemRepository items, BarcodeProperties properties,
            LabelProperties labels, BarcodeMapper mapper, AuditRecorder audit, Clock clock) {
        this.barcodes = barcodes;
        this.items = items;
        this.properties = properties;
        this.labels = labels;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    /** The label print screen's options. Printing is only a read of data already on screen, so nothing is recorded. */
    public LabelOptionsResponse labelOptions() {
        return new LabelOptionsResponse(
                labels.sizes().stream().map(s -> new LabelOptionsResponse.LabelSize(s.code(), s.label(),
                        plain(s.widthMm()), plain(s.heightMm()))).toList(),
                labels.fields().stream().map(f -> new LabelOptionsResponse.LabelField(f.code(), f.label(), f.defaultOn()))
                        .toList(),
                labels.maxPerJob());
    }

    public List<BarcodeKindResponse> kinds() {
        return KINDS;
    }

    @Transactional(readOnly = true)
    public ItemBarcodesResponse forItem(UUID itemId) {
        UUID tenantId = TenantContext.requireTenantId();
        Item item = items.findByTenantIdAndId(tenantId, itemId).orElseThrow(BarcodeService::itemNotFound);
        return new ItemBarcodesResponse(itemId, item.getName(), properties.maxPerItem(), listOf(itemId));
    }

    /** One medicine's barcodes, oldest first; none for a medicine that doesn't exist. */
    @Transactional(readOnly = true)
    public List<BarcodeResponse> listOf(UUID itemId) {
        return barcodes.findOfItem(TenantContext.requireTenantId(), itemId).stream().map(this::view).toList();
    }

    @Transactional(readOnly = true)
    public BarcodePageResponse search(String q, String kind, int page, int size) {
        String term = q == null || q.isBlank() ? null : SearchText.tidy(q);
        if (term != null && term.length() < MIN_SEARCH) {
            throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        String kindCode = kind == null || kind.isBlank() ? null : kind.trim().toUpperCase(Locale.ROOT);
        if (kindCode != null && KINDS.stream().noneMatch(k -> k.code().equals(kindCode))) {
            throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_BARCODE_KIND_UNKNOWN",
                    "Choose a barcode type from the list.");
        }
        Page<Barcode> found = barcodes.findAll(
                BarcodeSpecifications.matching(TenantContext.requireTenantId(), term, kindCode), Paging.at(page, size));
        return new BarcodePageResponse(found.getContent().stream().map(this::view).toList(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    /** What a scan finds: the barcode and its medicine. */
    @Transactional(readOnly = true)
    public BarcodeResponse lookup(String code) {
        return barcodes.findByCode(TenantContext.requireTenantId(), code.trim()).map(this::view)
                .orElseThrow(() -> notFound("No medicine has this barcode."));
    }

    @Transactional
    public BarcodeResponse add(UUID itemId, CreateBarcodeRequest request) {
        return addTo(changeable(itemId), request.code());
    }

    /** A new own-label EAN-13 (prefix 2) for the medicine, from the business's counter. */
    @Transactional
    public BarcodeResponse generate(UUID itemId) {
        return generateFor(changeable(itemId));
    }

    /** The barcodes of a medicine that is being added, inside that medicine's transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void addToNewItem(UUID itemId, List<String> codes, boolean generate) {
        if (codes.isEmpty() && !generate) {
            return;
        }
        Item item = items.findByTenantIdAndId(TenantContext.requireTenantId(), itemId)
                .orElseThrow(BarcodeService::itemNotFound);
        codes.forEach(code -> addTo(item, code));
        if (generate) {
            generateFor(item);
        }
    }

    @Transactional
    public void remove(UUID itemId, UUID barcodeId) {
        UUID tenantId = TenantContext.requireTenantId();
        Item item = items.findForUpdate(tenantId, itemId).orElseThrow(BarcodeService::itemNotFound);
        Barcode barcode = barcodes.findOfItem(tenantId, itemId, barcodeId)
                .orElseThrow(() -> notFound("This barcode doesn't exist."));
        barcodes.delete(barcode);
        barcodes.flush();
        audit.record(AuditEvent.of(AuditAction.DELETE, AuditEntity.ITEM, itemId,
                "Removed barcode " + barcode.getCode() + " from " + item.getName())
                .before(Map.of("barcode", barcode.getCode())));
    }

    /**
     * A merged-away medicine's barcodes go to the survivor in the merge's own transaction (the rule on {@code ItemsMerged}),
     * so a scan finds the survivor and the old codes stay unique.
     */
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    void onItemsMerged(ItemsMerged merged) {
        List<Barcode> moved = barcodes.findOfItem(merged.tenantId(), merged.mergedId());
        if (moved.isEmpty()) {
            return;
        }
        Item survivor = items.findByTenantIdAndId(merged.tenantId(), merged.keepId())
                .orElseThrow(BarcodeService::itemNotFound);
        Instant now = clock.instant();
        moved.forEach(b -> b.moveTo(survivor, userId(), now));
        barcodes.saveAllAndFlush(moved);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM, merged.keepId(),
                "Took over " + moved.size() + " barcode" + (moved.size() == 1 ? "" : "s") + " from a merged medicine")
                .after(Map.of("barcodesMoved", moved.size())));
    }

    /** The code tidied and its kind, or 400 with what is wrong with it. */
    static BarcodeRules.Parsed parse(String raw) {
        try {
            return BarcodeRules.parse(raw);
        } catch (BarcodeRules.Invalid e) {
            throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_BARCODE_INVALID", e.getMessage());
        }
    }

    /** The medicine, locked, unless it was merged away. */
    private Item changeable(UUID itemId) {
        Item item = items.findForUpdate(TenantContext.requireTenantId(), itemId)
                .orElseThrow(BarcodeService::itemNotFound);
        if (item.getMergedIntoId() != null) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_ITEM_MERGED", ItemMergeService.MERGED_MESSAGE);
        }
        return item;
    }

    private BarcodeResponse addTo(Item item, String rawCode) {
        BarcodeRules.Parsed parsed = parse(rawCode);
        checkRoom(item);
        barcodes.findByCode(item.getTenantId(), parsed.code()).ifPresent(b -> {
            throw taken(b.getItem().getName());
        });
        return save(item, parsed.code(), parsed.kind());
    }

    private BarcodeResponse generateFor(Item item) {
        checkRoom(item);
        for (int attempt = 0; attempt < GENERATE_ATTEMPTS; attempt++) {
            String code = BarcodeRules.internalCode(barcodes.nextInternalNumber(item.getTenantId(), clock.instant()));
            // Someone may have typed a 2... code by hand: skip to the next number instead of failing.
            if (!barcodes.codeInUse(item.getTenantId(), code)) {
                return save(item, code, BarcodeRules.INTERNAL);
            }
        }
        throw new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_BARCODE_GENERATE_FAILED",
                "Couldn't make a new barcode just now. Try again.");
    }

    private BarcodeResponse save(Item item, String code, String kind) {
        Barcode barcode = new Barcode(item, code, kind, userId(), clock.instant());
        try {
            barcodes.saveAndFlush(barcode);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains(CODE_INDEX)) {
                // Another save took the code since the check (the transaction is spoilt, so no lookup here).
                throw taken("another medicine");
            }
            throw e;
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM, item.getId(),
                "Added barcode " + code + " to " + item.getName()).after(Map.of("barcode", code)));
        return view(barcode);
    }

    private void checkRoom(Item item) {
        if (barcodes.countOfItem(item.getTenantId(), item.getId()) >= properties.maxPerItem()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "CATALOG_BARCODE_LIMIT",
                    "A medicine can have up to " + properties.maxPerItem() + " barcodes. Remove one first.");
        }
    }

    private BarcodeResponse view(Barcode barcode) {
        return mapper.toResponse(barcode, KINDS.stream().filter(k -> k.code().equals(barcode.getKind()))
                .map(BarcodeKindResponse::label).findFirst().orElse(barcode.getKind()));
    }

    private static String plain(BigDecimal mm) {
        return mm.stripTrailingZeros().toPlainString();
    }

    private static UUID userId() {
        return TenantContext.userId().orElse(null);
    }

    private static MarunthagamException itemNotFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
    }

    private static MarunthagamException notFound(String message) {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "CATALOG_BARCODE_NOT_FOUND", message);
    }

    private static MarunthagamException taken(String itemName) {
        return new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_DUPLICATE_BARCODE",
                "This barcode is already on " + itemName + ".");
    }
}
