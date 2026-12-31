package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.ItemsMerged;
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemMergeRules;
import com.setupsworks.marunthagam.modules.catalog.dto.request.MergeItemsRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemMergeResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.ItemMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Item merge (/masters/items/merge, CAT-11): a duplicate medicine ({@code mergeId}) is merged into another
 * ({@code keepId}). The controller checks the permission. The duplicate is never deleted: it becomes inactive, points at
 * the survivor and can't be changed again (history stays). Merging is final, there is no unmerge. One transaction; both
 * rows are locked in id order so two people merging the same pair in opposite directions can't deadlock. Rules are the
 * builder's choice, Prakalya to confirm (see the catalog AGENTS.md).
 */
@Service
public class ItemMergeService {

    static final String MERGED_MESSAGE = "This medicine was merged into another one and can no longer be changed.";

    private final ItemRepository items;
    private final DrugScheduleList schedules;
    private final ItemMapper mapper;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    ItemMergeService(ItemRepository items, DrugScheduleList schedules, ItemMapper mapper, AuditRecorder audit,
            ApplicationEventPublisher events, Clock clock) {
        this.items = items;
        this.schedules = schedules;
        this.mapper = mapper;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public ItemMergeResponse merge(MergeItemsRequest request) {
        UUID tenantId = TenantContext.requireTenantId();
        if (request.keepId().equals(request.mergeId())) {
            throw refused("CATALOG_ITEM_MERGE_SAME", "Pick two different medicines to merge.");
        }
        // Lock in a fixed order (by id) whichever way round the two were sent.
        boolean keepFirst = request.keepId().compareTo(request.mergeId()) < 0;
        Item first = lock(tenantId, keepFirst ? request.keepId() : request.mergeId());
        Item second = lock(tenantId, keepFirst ? request.mergeId() : request.keepId());
        Item keep = keepFirst ? first : second;
        Item merge = keepFirst ? second : first;

        if (keep.getMergedIntoId() != null || merge.getMergedIntoId() != null) {
            throw refused("CATALOG_ITEM_MERGE_ALREADY_MERGED",
                    "A medicine that was already merged into another can't be merged again.");
        }
        if (!keep.isActive() || !merge.isActive()) {
            throw refused("CATALOG_ITEM_MERGE_INACTIVE", "Both medicines must be active to be merged.");
        }
        if (keep.getVersion() != request.keepVersion() || merge.getVersion() != request.mergeVersion()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed one of these medicines just now. Reload to see the latest and try again.");
        }
        List<String> differing = ItemMergeRules.differingFields(facts(keep), facts(merge));
        if (!differing.isEmpty()) {
            throw mismatch(differing);
        }

        merge.mergeInto(keep, TenantContext.userId().orElse(null), clock.instant());
        items.saveAllAndFlush(List.of(merge, keep));

        Map<String, Object> before = new LinkedHashMap<>();
        before.put("active", true);
        before.put("mergedIntoId", null);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("active", false);
        after.put("mergedIntoId", keep.getId().toString());
        audit.record(AuditEvent.of(AuditAction.MERGE, AuditEntity.ITEM, merge.getId(),
                "Merged medicine " + merge.getName() + " into " + keep.getName()).before(before).after(after));
        Map<String, Object> keepBefore = new LinkedHashMap<>();
        keepBefore.put("mergedFromId", null);
        audit.record(AuditEvent.of(AuditAction.MERGE, AuditEntity.ITEM, keep.getId(),
                "Merged medicine " + merge.getName() + " into this medicine")
                .before(keepBefore).after(Map.of("mergedFromId", merge.getId().toString())));

        events.publishEvent(new ItemsMerged(tenantId, keep.getId(), merge.getId()));
        return new ItemMergeResponse(mapper.toResponse(keep, schedules.label(keep.getSchedule())), merge.getId());
    }

    private Item lock(UUID tenantId, UUID id) {
        return items.findForUpdate(tenantId, id).orElseThrow(ItemTexts::notFound);
    }

    private static ItemMergeRules.Facts facts(Item i) {
        return new ItemMergeRules.Facts(i.getManufacturer() == null ? null : i.getManufacturer().getId(),
                i.getDosageForm(), i.getSchedule());
    }

    /** Names each differing field in the message and in {@code errors[]} (field, code, message). */
    private static MarunthagamException mismatch(List<String> fields) {
        String names = String.join(", ", fields.stream().map(ItemMergeRules::label).toList());
        MarunthagamException e = refused("CATALOG_ITEM_MERGE_MISMATCH", "These medicines differ in " + names
                + ". Only medicines with the same manufacturer, dosage form and schedule can be merged.");
        e.setProperty("errors", fields.stream().map(f -> Map.of("field", f, "code", "MERGE_MISMATCH", "message",
                "The two medicines have a different " + ItemMergeRules.label(f) + ".")).toList());
        return e;
    }

    private static MarunthagamException refused(String code, String message) {
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, code, message);
    }
}
