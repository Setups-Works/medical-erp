package com.setupsworks.marunthagam.modules.catalog.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.marunthagam.modules.catalog.repository.BarcodeStore;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemProfileQueries;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemProfileQueries.Option;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemProfileQueries.Profile;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemDefaultsStore;
import com.setupsworks.marunthagam.modules.tenancy.api.WarehouseDirectory;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.catalog.service.BarcodeService.BarcodeView;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A medicine's product profile (CAT-25, CAT-02, CAT-14, CAT-04): department, nature, category, units, shelf life, flags,
 * the GST that applies to it today and its barcodes. Read only ({@code catalog.item.view}).
 *
 * <p>GST is never stored on the medicine as a number: when the HSN has a mapping today that rate applies ({@code HSN}),
 * otherwise the medicine's own rate row does ({@code ITEM}, non-pharma items, CAT-14), otherwise nothing is set
 * ({@code NONE}). A rate change on the tax master therefore reaches every medicine at once.
 */
@Service
public class ItemProfileService {

    static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private final ItemStore items;
    private final ItemProfileQueries queries;
    private final BarcodeStore barcodes;
    private final TaxRateDirectory taxRates;
    private final BarcodeProperties barcodeProperties;
    private final PermissionChecker permissions;
    private final Clock clock;
    private final ItemDefaultsStore defaultsStore;
    private final SupplierLookup suppliers;
    private final WarehouseDirectory warehouses;

    ItemProfileService(ItemStore items, ItemProfileQueries queries, BarcodeStore barcodes, TaxRateDirectory taxRates,
            BarcodeProperties barcodeProperties, PermissionChecker permissions, Clock clock,
            ItemDefaultsStore defaultsStore, SupplierLookup suppliers, WarehouseDirectory warehouses) {
        this.warehouses = warehouses;
        this.defaultsStore = defaultsStore;
        this.suppliers = suppliers;
        this.items = items;
        this.queries = queries;
        this.barcodes = barcodes;
        this.taxRates = taxRates;
        this.barcodeProperties = barcodeProperties;
        this.permissions = permissions;
        this.clock = clock;
    }

    public record Named(UUID id, String name) {
    }

    public record UnitRef(UUID id, String code, String name) {
    }

    /**
     * The GST in force today. {@code source} is HSN, ITEM or NONE; {@code rate} / {@code cess} are percentages with two
     * decimals (null for NONE); {@code taxRateId} is the rate row that applies.
     */
    public record Gst(String source, UUID taxRateId, String rate, String cess, boolean taxInclusive) {
    }

    public record ItemProfile(UUID itemId, String department, String departmentLabel, String nature,
            String natureLabel, Named category, Named therapeuticClass, Named storageCondition, UnitRef packUnit,
            UnitRef looseUnit, Integer shelfLifeMonths, Integer warrantyMonths, boolean barcodeEnabled,
            boolean batchEnabled, String remarks, String hsnCode, Gst gst, int maxBarcodes,
            List<BarcodeView> barcodes, ItemDefaultsView defaults) {
    }

    /** Price and stock defaults as decimal text; a null is not set. Suppliers are in rank order, names by the screen. */
    public record ItemDefaultsView(String purchaseDiscountPct, String saleDiscountPct, String maxDiscountPct,
            String minMarkupPct, String maxMarkupPct, String commissionPct, Integer leadTimeDays,
            List<PreferredSupplier> preferredSuppliers, Named defaultInWarehouse, Named defaultOutWarehouse) {
    }

    public record PreferredSupplier(UUID id, String name) {
    }

    @Transactional(readOnly = true)
    public ItemProfile get(UUID id) {
        permissions.require(ItemListService.VIEW);
        return build(TenantContext.requireTenantId(), id);
    }

    ItemProfile build(UUID tenantId, UUID id) {
        ItemStore.Detail item = items.find(tenantId, id, false).orElseThrow(ItemEditService::notFound);
        Profile p = queries.find(tenantId, id).orElseThrow(ItemEditService::notFound);
        ItemStore.Extras x = p.extras();
        List<BarcodeView> codes = barcodes.forItem(tenantId, id).stream().map(b -> new BarcodeView(b.id(), b.code(),
                b.kind(), BarcodeService.kindLabel(b.kind()), b.itemId(), b.itemName(), b.itemCode(), b.itemActive(),
                b.createdAt())).toList();
        return new ItemProfile(id, x.department(), label("item_department", x.department()), x.nature(),
                label("item_nature", x.nature()),
                p.category() == null ? null : new Named(p.category().id(), p.category().name()),
                p.therapeuticClass() == null ? null : new Named(p.therapeuticClass().id(), p.therapeuticClass().name()),
                p.storageCondition() == null ? null : new Named(p.storageCondition().id(), p.storageCondition().name()),
                p.packUnit() == null ? null : new UnitRef(p.packUnit().id(), p.packUnit().code(), p.packUnit().name()),
                p.looseUnit() == null ? null : new UnitRef(p.looseUnit().id(), p.looseUnit().code(), p.looseUnit().name()),
                x.shelfLifeMonths(), x.warrantyMonths(), x.barcodeEnabled(), x.batchEnabled(), x.remarks(),
                item.values().hsnCode(), gst(item.values().hsnCode(), x.taxRateId(), x.taxInclusive()),
                barcodeProperties.maxPerItem(), codes, defaults(tenantId, id));
    }

    private ItemDefaultsView defaults(UUID tenantId, UUID id) {
        return defaultsStore.find(tenantId, id).map(d -> new ItemDefaultsView(text(d.purchaseDiscountPct()),
                text(d.saleDiscountPct()), text(d.maxDiscountPct()), text(d.minMarkupPct()), text(d.maxMarkupPct()),
                text(d.commissionPct()), d.leadTimeDays(), d.preferredSupplierIds().stream()
                        .map(s -> suppliers.find(tenantId, s).map(r -> new PreferredSupplier(s, r.name())).orElse(null))
                        .filter(java.util.Objects::nonNull).toList(),
                warehouse(tenantId, d.defaultInWarehouseId()), warehouse(tenantId, d.defaultOutWarehouseId())))
                .orElse(null);
    }

    private Named warehouse(UUID tenantId, UUID id) {
        return id == null ? null : warehouses.find(tenantId, id).map(w -> new Named(w.id(), w.name())).orElse(null);
    }

    private static String text(java.math.BigDecimal v) {
        return v == null ? null : v.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    Gst gst(String hsn, UUID ownRateId, boolean inclusive) {
        LocalDate today = today();
        Optional<TaxRateDirectory.Rate> mapped = hsn == null ? Optional.empty() : taxRates.forHsn(hsn, today);
        if (mapped.isPresent()) {
            return gst("HSN", mapped.get(), inclusive);
        }
        Optional<TaxRateDirectory.Rate> own = ownRateId == null ? Optional.empty() : taxRates.rate(ownRateId);
        return own.map(r -> gst("ITEM", r, inclusive)).orElse(new Gst("NONE", null, null, null, inclusive));
    }

    LocalDate today() {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    private static Gst gst(String source, TaxRateDirectory.Rate r, boolean inclusive) {
        return new Gst(source, r.id(), plain(r.rate()), plain(r.cess()), inclusive);
    }

    private static String plain(BigDecimal n) {
        return n.setScale(2, java.math.RoundingMode.UNNECESSARY).toPlainString();
    }

    private String label(String list, String code) {
        if (code == null) {
            return null;
        }
        return queries.list(list).stream().filter(o -> o.code().equals(code)).map(Option::label).findFirst()
                .orElse(code);
    }
}
