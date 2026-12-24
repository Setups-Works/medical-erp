package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.ItemsMerged;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemMergeRules;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemQueries;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore;
import com.setupsworks.marunthagam.modules.catalog.service.ItemEditService.ItemDetail;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Item merge (/masters/items/merge, CAT-11, {@code catalog.item.merge}): a duplicate medicine ({@code mergeId}) is
 * merged into another ({@code keepId}). The duplicate is never deleted: it becomes inactive, points at the survivor
 * and can't be changed again (history stays). Merging is final, there is no unmerge. One transaction; both rows are
 * locked in id order so two people merging the same pair in opposite directions can't deadlock. Rules are the
 * builder's choice, Prakalya to confirm (see the catalog AGENTS.md).
 */
@Service
public class ItemMergeService {

    public static final String MERGE = "catalog.item.merge";
    static final String MERGED_MESSAGE = "This medicine was merged into another one and can no longer be changed.";

    private final ItemStore store;
    private final ItemQueries queries;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    ItemMergeService(ItemStore store, ItemQueries queries, PermissionChecker permissions, AuditRecorder audit,
            ApplicationEventPublisher events, Clock clock) {
        this.store = store;
        this.queries = queries;
        this.permissions = permissions;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    /** {@code keepVersion} / {@code mergeVersion}: the versions the person saw (optimistic lock). */
    public record MergeCommand(UUID keepId, UUID mergeId, long keepVersion, long mergeVersion) {
    }

    /** The surviving medicine (its new version is the ETag) and the id of the one that was merged away. */
    public record MergeResult(ItemDetail item, UUID mergedId) {
    }

    @Transactional
    public MergeResult merge(MergeCommand c) {
        permissions.require(MERGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();

        if (c.keepId().equals(c.mergeId())) {
            throw unprocessable("CATALOG_ITEM_MERGE_SAME", "Pick two different medicines to merge.");
        }
        // Lock in a fixed order (by id) whichever way round the two were sent.
        boolean keepFirst = c.keepId().compareTo(c.mergeId()) < 0;
        ItemStore.Detail first = store.find(tenantId, keepFirst ? c.keepId() : c.mergeId(), true)
                .orElseThrow(ItemEditService::notFound);
        ItemStore.Detail second = store.find(tenantId, keepFirst ? c.mergeId() : c.keepId(), true)
                .orElseThrow(ItemEditService::notFound);
        ItemStore.Detail keep = keepFirst ? first : second;
        ItemStore.Detail merge = keepFirst ? second : first;

        if (keep.mergedIntoId() != null || merge.mergedIntoId() != null) {
            throw unprocessable("CATALOG_ITEM_MERGE_ALREADY_MERGED",
                    "A medicine that was already merged into another can't be merged again.");
        }
        if (!keep.values().active() || !merge.values().active()) {
            throw unprocessable("CATALOG_ITEM_MERGE_INACTIVE", "Both medicines must be active to be merged.");
        }
        if (keep.version() != c.keepVersion() || merge.version() != c.mergeVersion()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed one of these medicines just now. Reload to see the latest and try again.");
        }
        List<String> differing = ItemMergeRules.differingFields(facts(keep), facts(merge));
        if (!differing.isEmpty()) {
            throw mismatch(differing);
        }

        store.markMerged(tenantId, merge.id(), keep.id(), userId, now);
        store.touch(tenantId, keep.id(), userId, now);

        Map<String, Object> before = new LinkedHashMap<>();
        before.put("active", true);
        before.put("mergedIntoId", null);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("active", false);
        after.put("mergedIntoId", keep.id().toString());
        audit.record(AuditEvent.of(AuditAction.MERGE, AuditEntity.ITEM, merge.id(),
                "Merged medicine " + merge.values().name() + " into " + keep.values().name())
                .before(before).after(after));
        Map<String, Object> keepBefore = new LinkedHashMap<>();
        keepBefore.put("mergedFromId", null);
        audit.record(AuditEvent.of(AuditAction.MERGE, AuditEntity.ITEM, keep.id(),
                "Merged medicine " + merge.values().name() + " into this medicine")
                .before(keepBefore).after(Map.of("mergedFromId", merge.id().toString())));

        events.publishEvent(new ItemsMerged(tenantId, keep.id(), merge.id()));

        ItemStore.Detail survivor = store.find(tenantId, keep.id(), false).orElseThrow(ItemEditService::notFound);
        return new MergeResult(ItemEditService.detail(survivor, queries.schedules()), merge.id());
    }

    private static ItemMergeRules.Facts facts(ItemStore.Detail d) {
        return new ItemMergeRules.Facts(d.values().manufacturerId(), d.values().dosageForm(), d.values().schedule());
    }

    /** 422 naming each differing field in the message and in {@code errors[]} (field, code, message). */
    private static MarunthagamException mismatch(List<String> fields) {
        String names = String.join(", ", fields.stream().map(ItemMergeRules::label).toList());
        MarunthagamException e = unprocessable("CATALOG_ITEM_MERGE_MISMATCH", "These medicines differ in " + names
                + ". Only medicines with the same manufacturer, dosage form and schedule can be merged.");
        e.setProperty("errors", fields.stream().map(f -> Map.of("field", f, "code", "MERGE_MISMATCH", "message",
                "The two medicines have a different " + ItemMergeRules.label(f) + ".")).toList());
        return e;
    }

    private static MarunthagamException unprocessable(String code, String message) {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }
}
