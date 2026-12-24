package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.domain.DiscontinuationRules;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemQueries;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore;
import com.setupsworks.marunthagam.modules.catalog.service.ItemEditService.ItemDetail;
import com.setupsworks.marunthagam.modules.catalog.service.ItemEditService.ReplacementItem;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Discontinued items (/masters/items/discontinued, CAT-28): list the flagged medicines (needs
 * {@code catalog.item.view}), flag one with a date, a reason and an optional replacement, and put one back in use
 * (both need {@code catalog.item.discontinue}). A discontinued medicine stays active and visible: it is a flag, not a
 * deactivation. Writes are optimistic (If-Match = version) and audited as an UPDATE of the medicine with the changed
 * values; saving what is already there writes nothing. Blocking purchase / PO / sale is for those modules: they ask
 * {@code catalog.api.CatalogFacade.isDiscontinued}.
 */
@Service
public class ItemDiscontinuationService {

    public static final String DISCONTINUE = "catalog.item.discontinue";

    private final ItemStore store;
    private final ItemQueries queries;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    ItemDiscontinuationService(ItemStore store, ItemQueries queries, PermissionChecker permissions,
            AuditRecorder audit, Clock clock) {
        this.store = store;
        this.queries = queries;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** One flagged medicine on the page. {@code version} is what resume sends back in If-Match. */
    public record DiscontinuedItem(UUID id, String code, String name, UUID manufacturerId, String manufacturerName,
            boolean active, LocalDate discontinuedAt, String reason, ReplacementItem replacement, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record DiscontinuedPage(List<DiscontinuedItem> items, int page, int size, long totalItems, int totalPages) {
    }

    /** The values of PUT /discontinuation; the reason is already trimmed (blank = null) by the controller. */
    public record Discontinue(LocalDate discontinuedAt, String reason, UUID replacementItemId, long version) {
    }

    @Transactional(readOnly = true)
    public DiscontinuedPage list(String q, int page, int size) {
        permissions.require(ItemListService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = ItemListService.searchText(q);
        long total = queries.countDiscontinued(tenantId, search);
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) page * size;
        List<DiscontinuedItem> items = offset >= total ? List.of()
                : queries.discontinuedPage(tenantId, search, (int) offset, size).stream()
                        .map(r -> new DiscontinuedItem(r.id(), r.code(), r.name(), r.manufacturerId(),
                                r.manufacturerName(), r.active(), r.discontinuedAt(), r.reason(),
                                r.replacementId() == null ? null : new ReplacementItem(r.replacementId(),
                                        r.replacementName()), r.version()))
                        .toList();
        int totalPages = (int) ((total + size - 1) / size);
        return new DiscontinuedPage(items, page, size, total, totalPages);
    }

    /** Sets the flag, or changes its date, reason or replacement. */
    @Transactional
    public ItemDetail discontinue(UUID id, Discontinue c) {
        permissions.require(DISCONTINUE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();

        ItemStore.Detail current = lock(tenantId, id, c.version());
        String reason = DiscontinuationRules.tidyReason(c.reason());
        DiscontinuationRules.checkDateAndReason(c.discontinuedAt(), reason, DiscontinuationRules.today(clock));
        DiscontinuationRules.ensureCanBeFlagged(current.values().active());

        ItemStore.Discontinuation flag = current.discontinuation();
        UUID replacementId = c.replacementItemId();
        String replacementName = flag == null ? null : flag.replacementName();
        if (replacementId == null) {
            replacementName = null;
        } else if (flag == null || !replacementId.equals(flag.replacementId())) {
            // Checked only when it changes: a replacement that was fine when chosen and went inactive later must not
            // make an unchanged save fail.
            ItemStore.Candidate found = store.candidate(tenantId, replacementId).orElse(null);
            DiscontinuationRules.ensureValidReplacement(id, replacementId,
                    found == null ? null : new DiscontinuationRules.Candidate(found.active(), found.discontinued()));
            replacementName = found.name();
        }

        Map<String, Object> before = auditValues(flag);
        Map<String, Object> after = auditValues(c.discontinuedAt(), reason, replacementName);
        boolean unchanged = flag != null && flag.at().equals(c.discontinuedAt()) && flag.reason().equals(reason)
                && Objects.equals(flag.replacementId(), replacementId);
        if (unchanged) {
            // Nothing changed: no new version, no audit entry.
            return ItemEditService.detail(current, queries.schedules());
        }

        store.setDiscontinuation(tenantId, id, c.discontinuedAt(), reason, replacementId, userId, now);
        before.keySet().removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        after.keySet().retainAll(before.keySet().isEmpty() ? after.keySet() : before.keySet());
        String name = current.values().name();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM, id,
                (flag == null ? "Marked " + name + " discontinued" : "Changed the discontinuation of " + name))
                .before(before).after(after));
        return ItemEditService.detail(store.find(tenantId, id, false).orElseThrow(ItemDiscontinuationService::notFound),
                queries.schedules());
    }

    /** Puts a discontinued medicine back in use: clears the date, reason and replacement. */
    @Transactional
    public ItemDetail resume(UUID id, long version) {
        permissions.require(DISCONTINUE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);

        ItemStore.Detail current = lock(tenantId, id, version);
        ItemStore.Discontinuation flag = current.discontinuation();
        if (flag == null) {
            // Already in use: no new version, no audit entry.
            return ItemEditService.detail(current, queries.schedules());
        }
        store.clearDiscontinuation(tenantId, id, userId, clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.ITEM, id,
                "Put " + current.values().name() + " back in use")
                .before(auditValues(flag)).after(auditValues(null, null, null)));
        return ItemEditService.detail(store.find(tenantId, id, false).orElseThrow(ItemDiscontinuationService::notFound),
                queries.schedules());
    }

    /** The medicine with its row locked, or 404 (also another tenant's) / 409 when the version is stale. */
    private ItemStore.Detail lock(UUID tenantId, UUID id, long version) {
        ItemStore.Detail current = store.find(tenantId, id, true).orElseThrow(ItemDiscontinuationService::notFound);
        if (current.version() != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this medicine just now. Reload to see the latest and try again.");
        }
        return current;
    }

    private static Map<String, Object> auditValues(ItemStore.Discontinuation f) {
        return f == null ? auditValues(null, null, null) : auditValues(f.at(), f.reason(), f.replacementName());
    }

    /** Audit view: the date as ISO text, the replacement by name. */
    private static Map<String, Object> auditValues(LocalDate at, String reason, String replacementName) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("discontinuedAt", at == null ? null : at.toString());
        m.put("discontinuedReason", reason);
        m.put("replacement", replacementName);
        return m;
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist.");
    }
}
