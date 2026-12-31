package com.setupsworks.marunthagam.modules.catalog.service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemSubstitutesResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.ItemMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Substitute medicines (/masters/items/[id]/substitutes, CAT-09): other active medicines of the business with the same
 * composition (same salts, same strengths, in any order) in the same dosage form. A medicine with no composition or no
 * dosage form has no substitutes, and the answer says why instead of an empty list. Read only; the controller checks
 * the permission.
 */
@Service
public class ItemSubstituteService {

    static final int LIMIT = 100;
    /** Why a medicine has no lookup. */
    private static final String NO_COMPOSITION = "NO_COMPOSITION";
    private static final String NO_DOSAGE_FORM = "NO_DOSAGE_FORM";

    private final ItemRepository items;
    private final DrugScheduleList schedules;
    private final ItemMapper mapper;

    ItemSubstituteService(ItemRepository items, DrugScheduleList schedules, ItemMapper mapper) {
        this.items = items;
        this.schedules = schedules;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public ItemSubstitutesResponse substitutes(UUID id) {
        Item item = items.findByTenantIdAndId(TenantContext.requireTenantId(), id).orElseThrow(ItemTexts::notFound);
        if (ItemTexts.text(item.getComposition()) == null || item.getCompositionKey() == null) {
            return none(item, NO_COMPOSITION);
        }
        if (ItemTexts.text(item.getDosageForm()) == null) {
            return none(item, NO_DOSAGE_FORM);
        }
        List<Item> found = items.findSubstitutes(item.getTenantId(), id, item.getCompositionKey(),
                item.getDosageForm(), Limit.of(LIMIT + 1));
        Map<String, String> labels = schedules.labels();
        return new ItemSubstitutesResponse(mapper.toSubstituteSource(item), null, found.stream().limit(LIMIT)
                .map(s -> mapper.toSubstitute(s, DrugScheduleList.label(labels, s.getSchedule()),
                        !Objects.equals(s.getSchedule(), item.getSchedule()))).toList(), found.size() > LIMIT);
    }

    private ItemSubstitutesResponse none(Item item, String reason) {
        return new ItemSubstitutesResponse(mapper.toSubstituteSource(item), reason, List.of(), false);
    }
}
