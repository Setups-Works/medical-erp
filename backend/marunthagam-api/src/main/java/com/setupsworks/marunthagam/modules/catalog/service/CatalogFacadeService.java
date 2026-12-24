package com.setupsworks.marunthagam.modules.catalog.service;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemHsnQueries;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore;
import com.setupsworks.marunthagam.modules.catalog.repository.RestrictedItemQueries;
import com.setupsworks.marunthagam.modules.catalog.repository.ScheduleRuleStore;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemSubstituteQueries;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What other modules ask the catalog. No permission check on purpose: the calling module checked its own permission
 * (a sale is allowed by {@code sales.*}, not by seeing the medicine master); the tenant comes from the request.
 */
@Service
@Transactional(readOnly = true)
class CatalogFacadeService implements CatalogFacade {

    private final ItemStore store;
    private final ItemHsnQueries hsn;
    private final ScheduleRuleStore scheduleRules;
    private final ItemSubstituteQueries substitutes;
    private final RestrictedItemQueries restricted;

    CatalogFacadeService(ItemStore store, ItemHsnQueries hsn, ScheduleRuleStore scheduleRules, ItemSubstituteQueries substitutes,
            RestrictedItemQueries restricted) {
        this.store = store;
        this.hsn = hsn;
        this.scheduleRules = scheduleRules;
        this.substitutes = substitutes;
        this.restricted = restricted;
    }

    @Override
    public boolean isDiscontinued(UUID itemId) {
        return store.isDiscontinued(TenantContext.requireTenantId(), itemId);
    }

    @Override
    public Optional<ItemRef> findItem(UUID itemId) {
        return store.candidate(TenantContext.requireTenantId(), itemId)
                .map(c -> new ItemRef(c.id(), c.name(), c.active(), c.discontinued()));
    }

    @Override
    public Optional<UUID> manufacturerOf(UUID itemId) {
        return store.manufacturerOf(TenantContext.requireTenantId(), itemId);
    }

    @Override
    public Optional<String> manufacturerName(UUID manufacturerId) {
        return store.manufacturerName(TenantContext.requireTenantId(), manufacturerId);
    }

    @Override
    public List<HsnUse> hsnInUse() {
        return hsn.inUse(TenantContext.requireTenantId());
    }

    @Override
    public List<ItemRef> itemsWithoutHsn(int limit) {
        return hsn.withoutHsn(TenantContext.requireTenantId(), limit);
    }

    @Override
    public long countItemsWithoutHsn() {
        return hsn.countWithoutHsn(TenantContext.requireTenantId());
    }

    @Override
    public Optional<ScheduleRetention> scheduleRetention(String scheduleCode) {
        return scheduleRules.find(TenantContext.requireTenantId(), scheduleCode, false)
                .map(r -> new ScheduleRetention(scheduleCode, r.values().retentionYears(), r.values().source()));
    }

    @Override
    public List<ScheduleOption> drugSchedules() {
        return scheduleRules.list(TenantContext.requireTenantId()).stream()
                .map(r -> new ScheduleOption(r.code(), r.label())).toList();
    }

    @Override
    public List<UUID> substituteIds(UUID itemId) {
        UUID tenantId = TenantContext.requireTenantId();
        return store.find(tenantId, itemId, false)
                .filter(d -> d.values().dosageForm() != null && !d.values().dosageForm().isBlank())
                .map(d -> substitutes.find(tenantId, itemId, ItemSubstituteService.LIMIT).stream()
                        .filter(s -> !s.discontinued()).map(ItemSubstituteService.Substitute::id).toList())
                .orElse(List.of());
    }

    @Override
    public List<ScheduleRule> scheduleRules() {
        return scheduleRules.list(TenantContext.requireTenantId()).stream()
                .map(r -> new ScheduleRule(r.code(), r.label(), r.values().rxRequired(), r.values().registerRequired(),
                        r.values().retentionYears(), r.values().source())).toList();
    }

    @Override
    public RestrictedItemPage restrictedItems(String q, String scheduleCode, Collection<UUID> onlyItemIds, int offset,
            int limit) {
        return restricted.page(TenantContext.requireTenantId(), UNSCHEDULED_CODE, q, scheduleCode, onlyItemIds, offset,
                limit);
    }

    @Override
    public List<RestrictedGroup> restrictedGroups() {
        return restricted.groups(TenantContext.requireTenantId(), UNSCHEDULED_CODE);
    }

    @Override
    public long countRestrictedAmong(Collection<UUID> itemIds) {
        return restricted.countAmong(TenantContext.requireTenantId(), UNSCHEDULED_CODE, itemIds);
    }

    @Override
    public Optional<RestrictedItem> classifiedItem(UUID itemId) {
        return restricted.find(TenantContext.requireTenantId(), UNSCHEDULED_CODE, itemId);
    }

    @Override
    public java.util.List<RestrictedItem> classifiedItems(Collection<UUID> itemIds) {
        return restricted.findAll(TenantContext.requireTenantId(), UNSCHEDULED_CODE, itemIds);
    }
}
