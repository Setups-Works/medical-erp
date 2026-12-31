package com.setupsworks.marunthagam.modules.catalog.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemDefaults;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemProfileResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.NamedResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.ItemProfileMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.PreferredSupplierRepository;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.WarehouseDirectory;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A medicine's product profile (CAT-25, CAT-02, CAT-14, CAT-04): department, nature, category, units, shelf life, flags,
 * the GST that applies to it today and its barcodes. Read only; the controller checks the permission.
 *
 * <p>GST is never stored on the medicine as a number: when the HSN has a mapping today that rate applies ({@code HSN}),
 * otherwise the medicine's own rate row does ({@code ITEM}, non-pharma items, CAT-14), otherwise nothing is set
 * ({@code NONE}). A rate change on the tax master therefore reaches every medicine at once.
 */
@Service
public class ItemProfileService {

    static final String DEPARTMENT_LIST = "item_department";
    static final String NATURE_LIST = "item_nature";

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private final ItemRepository items;
    private final PreferredSupplierRepository preferredSuppliers;
    private final BarcodeService barcodes;
    private final BarcodeProperties barcodeProperties;
    private final TaxRateDirectory taxRates;
    private final LookupLists lookups;
    private final SupplierLookup suppliers;
    private final WarehouseDirectory warehouses;
    private final ItemProfileMapper mapper;
    private final Clock clock;

    ItemProfileService(ItemRepository items, PreferredSupplierRepository preferredSuppliers, BarcodeService barcodes,
            BarcodeProperties barcodeProperties, TaxRateDirectory taxRates, LookupLists lookups,
            SupplierLookup suppliers, WarehouseDirectory warehouses, ItemProfileMapper mapper, Clock clock) {
        this.items = items;
        this.preferredSuppliers = preferredSuppliers;
        this.barcodes = barcodes;
        this.barcodeProperties = barcodeProperties;
        this.taxRates = taxRates;
        this.lookups = lookups;
        this.suppliers = suppliers;
        this.warehouses = warehouses;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ItemProfileResponse get(UUID id) {
        return of(items.findByTenantIdAndId(TenantContext.requireTenantId(), id).orElseThrow(ItemTexts::notFound));
    }

    /** For a caller that has the medicine, in the same transaction. */
    ItemProfileResponse of(Item item) {
        return mapper.toResponse(item, label(DEPARTMENT_LIST, item.getDepartment()),
                label(NATURE_LIST, item.getNature()), gst(item), barcodeProperties.maxPerItem(),
                barcodes.listOf(item.getId()), defaults(item));
    }

    LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    private ItemProfileResponse.Gst gst(Item item) {
        TaxRateDirectory.Rate mapped = item.getHsnCode() == null ? null
                : taxRates.forHsn(item.getHsnCode(), today()).orElse(null);
        if (mapped != null) {
            return mapper.toGst("HSN", mapped, item.isTaxInclusive());
        }
        TaxRateDirectory.Rate own = item.getTaxRateId() == null ? null
                : taxRates.rate(item.getTaxRateId()).orElse(null);
        return mapper.toGst(own == null ? "NONE" : "ITEM", own, item.isTaxInclusive());
    }

    private ItemProfileResponse.Defaults defaults(Item item) {
        UUID tenantId = item.getTenantId();
        ItemDefaults values = item.defaults(preferredSuppliers.findSupplierIds(tenantId, item.getId()));
        List<ItemProfileResponse.Supplier> named = values.preferredSupplierIds().stream()
                .flatMap(s -> suppliers.find(tenantId, s).stream()
                        .map(r -> new ItemProfileResponse.Supplier(s, r.name()))).toList();
        return mapper.toDefaults(values, named, warehouse(tenantId, values.defaultInWarehouseId()),
                warehouse(tenantId, values.defaultOutWarehouseId()));
    }

    private NamedResponse warehouse(UUID tenantId, UUID id) {
        return id == null ? null
                : warehouses.find(tenantId, id).map(w -> new NamedResponse(w.id(), w.name())).orElse(null);
    }

    /** The code itself when it is no longer on the list. */
    private String label(String list, String code) {
        return code == null ? null : lookups.options(list).stream().filter(o -> o.code().equals(code))
                .map(LookupLists.LookupItem::label).findFirst().orElse(code);
    }
}
