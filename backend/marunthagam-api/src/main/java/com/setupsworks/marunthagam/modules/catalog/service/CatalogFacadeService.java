package com.setupsworks.marunthagam.modules.catalog.service;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.domain.Manufacturer;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.ManufacturerRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.RestrictedItemQueries;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What other modules ask the catalog. No permission check on purpose: the calling module checked its own permission
 * (a sale is allowed by {@code sales.*}, not by seeing the medicine master); the tenant comes from the request.
 */
@Service
@Transactional(readOnly = true)
class CatalogFacadeService implements CatalogFacade {

    private final ItemRepository items;
    private final ManufacturerRepository companies;
    private final DrugScheduleService schedules;
    private final RestrictedItemQueries restricted;

    CatalogFacadeService(ItemRepository items, ManufacturerRepository companies, DrugScheduleService schedules,
            RestrictedItemQueries restricted) {
        this.items = items;
        this.companies = companies;
        this.schedules = schedules;
        this.restricted = restricted;
    }

    @Override
    public boolean isDiscontinued(UUID itemId) {
        return item(itemId).filter(Item::isDiscontinued).isPresent();
    }

    @Override
    public Optional<ItemRef> findItem(UUID itemId) {
        return item(itemId).map(CatalogFacadeService::ref);
    }

    @Override
    public Optional<UUID> manufacturerOf(UUID itemId) {
        return item(itemId).map(Item::getManufacturer).map(Manufacturer::getId);
    }

    @Override
    public Optional<String> manufacturerName(UUID manufacturerId) {
        return companies.findByTenantIdAndId(TenantContext.requireTenantId(), manufacturerId).map(Manufacturer::getName);
    }

    @Override
    public List<HsnUse> hsnInUse() {
        return items.countByHsn(TenantContext.requireTenantId()).stream()
                .map(h -> new HsnUse(h.getHsn(), h.getTotal())).toList();
    }

    @Override
    public List<ItemRef> itemsWithoutHsn(int limit) {
        return items.findWithoutHsn(TenantContext.requireTenantId(), Limit.of(limit)).stream()
                .map(CatalogFacadeService::ref).toList();
    }

    @Override
    public long countItemsWithoutHsn() {
        return items.countWithoutHsn(TenantContext.requireTenantId());
    }

    @Override
    public Optional<ScheduleRetention> scheduleRetention(String scheduleCode) {
        return schedules.recordedRules().stream().filter(r -> r.code().equals(scheduleCode)).findFirst()
                .map(r -> new ScheduleRetention(scheduleCode, r.retentionYears(), r.source()));
    }

    @Override
    public List<ScheduleOption> drugSchedules() {
        return schedules.recordedRules().stream().map(r -> new ScheduleOption(r.code(), r.label())).toList();
    }

    @Override
    public List<UUID> substituteIds(UUID itemId) {
        return item(itemId).filter(i -> i.getCompositionKey() != null && i.getDosageForm() != null
                        && !i.getDosageForm().isBlank())
                .map(i -> items.findSubstitutes(i.getTenantId(), itemId, i.getCompositionKey(), i.getDosageForm(),
                        Limit.of(ItemSubstituteService.LIMIT)).stream()
                        .filter(s -> !s.isDiscontinued()).map(Item::getId).toList())
                .orElse(List.of());
    }

    @Override
    public List<ScheduleRule> scheduleRules() {
        return schedules.recordedRules();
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

    private Optional<Item> item(UUID id) {
        return items.findByTenantIdAndId(TenantContext.requireTenantId(), id);
    }

    private static ItemRef ref(Item i) {
        return new ItemRef(i.getId(), i.getName(), i.isActive(), i.isDiscontinued());
    }
}
