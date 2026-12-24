package com.setupsworks.marunthagam.modules.catalog.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemSubstituteQueries;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Substitute medicines (/masters/items/[id]/substitutes, CAT-09): other active medicines of the business with the same
 * composition (same salts, same strengths, in any order) in the same dosage form. A medicine with no composition or no
 * dosage form has no substitutes, and the answer says why instead of an empty list. Read only; needs
 * {@code catalog.item.view}. Stock and "shown at POS when out of stock" wait for inventory and billing.
 */
@Service
public class ItemSubstituteService {

    public static final int LIMIT = 100;

    /** Why a medicine has no lookup: null when it can be looked up. */
    public static final String NO_COMPOSITION = "NO_COMPOSITION";
    public static final String NO_DOSAGE_FORM = "NO_DOSAGE_FORM";

    public record SubstituteSource(UUID id, String name, String composition, String dosageForm) {
    }

    public record Substitute(UUID id, String code, String name, String brand, String manufacturerName, String packLabel,
            String schedule, String scheduleLabel, Boolean rxRequired, boolean scheduleDiffers, boolean discontinued) {
    }

    public record ItemSubstitutes(SubstituteSource item, String unavailableReason, List<Substitute> items, boolean truncated) {
    }

    private final ItemStore store;
    private final ItemSubstituteQueries queries;
    private final PermissionChecker permissions;

    ItemSubstituteService(ItemStore store, ItemSubstituteQueries queries, PermissionChecker permissions) {
        this.store = store;
        this.queries = queries;
        this.permissions = permissions;
    }

    @Transactional(readOnly = true)
    public ItemSubstitutes substitutes(UUID id) {
        permissions.require(ItemListService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        ItemStore.Detail d = store.find(tenantId, id, false).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "CATALOG_ITEM_NOT_FOUND", "This medicine doesn't exist."));
        SubstituteSource source = new SubstituteSource(d.id(), d.values().name(), d.values().composition(), d.values().dosageForm());
        if (isBlank(d.values().composition()) || !queries.hasKey(tenantId, id)) {
            return new ItemSubstitutes(source, NO_COMPOSITION, List.of(), false);
        }
        if (isBlank(d.values().dosageForm())) {
            return new ItemSubstitutes(source, NO_DOSAGE_FORM, List.of(), false);
        }
        List<Substitute> rows = queries.find(tenantId, id, LIMIT + 1);
        boolean truncated = rows.size() > LIMIT;
        return new ItemSubstitutes(source, null, truncated ? rows.subList(0, LIMIT) : rows, truncated);
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
