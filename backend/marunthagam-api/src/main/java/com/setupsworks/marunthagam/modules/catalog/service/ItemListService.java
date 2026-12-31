package com.setupsworks.marunthagam.modules.catalog.service;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.dto.request.ItemStatusFilter;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemListOptionsResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemPageResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.ItemMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemFilter;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemSpecifications;
import com.setupsworks.marunthagam.modules.catalog.repository.ManufacturerRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Medicine list (/masters/items, CAT-01): search by name, brand, generic name, composition or code, filters for
 * manufacturer, dosage form, schedule and status, server paging. Read only; the controller checks the permission.
 */
@Service
public class ItemListService {

    private final ItemRepository items;
    private final ManufacturerRepository companies;
    private final DrugScheduleList schedules;
    private final ItemMapper mapper;

    ItemListService(ItemRepository items, ManufacturerRepository companies, DrugScheduleList schedules,
            ItemMapper mapper) {
        this.items = items;
        this.companies = companies;
        this.schedules = schedules;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public ItemListOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        return new ItemListOptionsResponse(companies.findInUse(tenantId).stream().map(mapper::toOption).toList(),
                items.findDosageForms(tenantId), schedules.options());
    }

    @Transactional(readOnly = true)
    public ItemPageResponse list(String q, UUID manufacturerId, String dosageForm, String schedule,
            ItemStatusFilter status, int page, int size) {
        ItemFilter filter = filter(q, manufacturerId, dosageForm, schedule, status);
        Page<Item> found = items.findAll(ItemSpecifications.list(filter), Paging.at(page, size));
        Map<String, String> labels = schedules.labels();
        return new ItemPageResponse(found.getContent().stream()
                .map(i -> mapper.toSummary(i, DrugScheduleList.label(labels, i.getSchedule()))).toList(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    /**
     * Turns the list's query-string values into the filter and refuses a bad one. Shared with the Medicine export and
     * the bulk update (PLT-25), so both mean exactly what the filtered list shows.
     */
    ItemFilter filter(String q, UUID manufacturerId, String dosageForm, String schedule, ItemStatusFilter status) {
        String search = ItemTexts.search(q);
        String code = ItemTexts.text(schedule);
        if (code != null) {
            code = code.toUpperCase(Locale.ROOT);
            if (!ItemFilter.NO_SCHEDULE.equals(code) && !schedules.contains(code)) {
                throw new MarunthagamException(ErrorKind.INVALID, "CATALOG_SCHEDULE_UNKNOWN",
                        "Choose a schedule from the list.");
            }
        }
        Boolean active = switch (status) {
            case ACTIVE -> Boolean.TRUE;
            case INACTIVE -> Boolean.FALSE;
            case ALL -> null;
        };
        return new ItemFilter(TenantContext.requireTenantId(), search, manufacturerId, ItemTexts.text(dosageForm), code,
                active);
    }
}
