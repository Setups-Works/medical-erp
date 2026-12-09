package com.setupsworks.meno.modules.catalog.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.meno.modules.catalog.api.CatalogFacade;
import com.setupsworks.meno.modules.catalog.repository.ItemHsnQueries;
import com.setupsworks.meno.modules.catalog.repository.ItemStore;
import com.setupsworks.meno.modules.catalog.repository.ScheduleRuleStore;
import com.setupsworks.meno.modules.catalog.repository.ItemSubstituteQueries;
import com.setupsworks.meno.security.TenantContext;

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

    CatalogFacadeService(ItemStore store, ItemHsnQueries hsn, ScheduleRuleStore scheduleRules, ItemSubstituteQueries substitutes) {
        this.store = store;
        this.hsn = hsn;
        this.scheduleRules = scheduleRules;
        this.substitutes = substitutes;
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
}
