package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.DiscontinuationRules;
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.dto.request.DiscontinueItemRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.DiscontinuedPageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.ItemMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemSpecifications;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Discontinued items (/masters/items/discontinued, CAT-28): list the flagged medicines, flag one with a date, a reason
 * and an optional replacement, and put one back in use. The controller checks the permissions. A discontinued medicine
 * stays active and visible: it is a flag, not a deactivation. Writes are optimistic (If-Match = version) and audited as
 * an UPDATE of the medicine with the changed values; saving what is already there writes nothing. Blocking purchase /
 * PO / sale is for those modules: they ask {@code catalog.api.CatalogFacade.isDiscontinued}.
 */
@Service
public class ItemDiscontinuationService {

    private final ItemRepository items;
    private final DrugScheduleList schedules;
    private final ItemMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    ItemDiscontinuationService(ItemRepository items, DrugScheduleList schedules, ItemMapper mapper,
            AuditRecorder audit, Clock clock) {
        this.items = items;
        this.schedules = schedules;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DiscontinuedPageResponse list(String q, int page, int size) {
        Page<Item> found = items.findAll(
                ItemSpecifications.discontinued(TenantContext.requireTenantId(), ItemTexts.search(q)),
                Paging.at(page, size));
        return new DiscontinuedPageResponse(found.getContent().stream().map(mapper::toDiscontinued).toList(), page,
                size, found.getTotalElements(), found.getTotalPages());
    }

    /** Sets the flag, or changes its date, reason or replacement. */
    @Transactional
    public ItemResponse discontinue(UUID id, DiscontinueItemRequest request, long version) {
        Item item = lock(id, version);
        LocalDate at = request.discontinuedAt();
        String reason = DiscontinuationRules.tidyReason(request.reason());
        DiscontinuationRules.checkDateAndReason(at, reason, DiscontinuationRules.today(clock));
        DiscontinuationRules.ensureCanBeFlagged(item.isActive());
        Item replacement = replacement(item, request.replacementItemId());

        if (at.equals(item.getDiscontinuedAt()) && reason.equals(item.getDiscontinuedReason())
                && replacement == item.getReplacement()) {
            return response(item); // nothing changed: no new version, no audit entry
        }
        boolean flagged = item.isDiscontinued();
        Map<String, Object> before = auditValues(item);
        item.discontinue(at, reason, replacement, TenantContext.userId().orElse(null), clock.instant());
        items.saveAndFlush(item);
        Map<String, Object> after = auditValues(item);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet().isEmpty() ? after.keySet() : before.keySet());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM, id, flagged
                ? "Changed the discontinuation of " + item.getName() : "Marked " + item.getName() + " discontinued")
                .before(before).after(after));
        return response(item);
    }

    /** Puts a discontinued medicine back in use: clears the date, reason and replacement. */
    @Transactional
    public ItemResponse resume(UUID id, long version) {
        Item item = lock(id, version);
        if (!item.isDiscontinued()) {
            return response(item); // already in use: no new version, no audit entry
        }
        Map<String, Object> before = auditValues(item);
        item.resume(TenantContext.userId().orElse(null), clock.instant());
        items.saveAndFlush(item);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM, id, "Put " + item.getName() + " back in use")
                .before(before).after(auditValues(item)));
        return response(item);
    }

    /** The medicine with its row locked, or 404 (also another tenant's) / 409 when the version is stale. */
    private Item lock(UUID id, long version) {
        Item item = items.findForUpdate(TenantContext.requireTenantId(), id).orElseThrow(ItemTexts::notFound);
        if (item.getVersion() != version) {
            throw ItemTexts.changedByOther();
        }
        return item;
    }

    /**
     * Checked only when it changes: a replacement that was fine when chosen and went inactive later must not make an
     * unchanged save fail.
     */
    private Item replacement(Item item, UUID replacementId) {
        Item now = item.getReplacement();
        if (replacementId == null || now != null && replacementId.equals(now.getId())) {
            return replacementId == null ? null : now;
        }
        Item found = items.findByTenantIdAndId(item.getTenantId(), replacementId).orElse(null);
        DiscontinuationRules.ensureValidReplacement(item.getId(), replacementId, found == null ? null
                : new DiscontinuationRules.Candidate(found.isActive(), found.isDiscontinued()));
        return found;
    }

    /** The date as ISO text, the replacement by name. */
    private static Map<String, Object> auditValues(Item item) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("discontinuedAt", item.getDiscontinuedAt() == null ? null : item.getDiscontinuedAt().toString());
        m.put("discontinuedReason", item.getDiscontinuedReason());
        m.put("replacement", item.getReplacement() == null ? null : item.getReplacement().getName());
        return m;
    }

    private ItemResponse response(Item item) {
        return mapper.toResponse(item, schedules.label(item.getSchedule()));
    }
}
