package com.setupsworks.meno.modules.catalog.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.common.persistence.Uuids;
import com.setupsworks.meno.modules.audit.api.AuditAction;
import com.setupsworks.meno.modules.audit.api.AuditEntity;
import com.setupsworks.meno.modules.audit.api.AuditEvent;
import com.setupsworks.meno.modules.audit.api.AuditRecorder;
import com.setupsworks.meno.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.meno.modules.catalog.api.UnitConversions;
import com.setupsworks.meno.modules.catalog.domain.BarcodeRules;
import com.setupsworks.meno.modules.catalog.domain.ItemFieldRules;
import com.setupsworks.meno.modules.catalog.repository.CategoryStore;
import com.setupsworks.meno.modules.catalog.repository.ItemProfileQueries;
import com.setupsworks.meno.modules.catalog.repository.ItemProfileQueries.Option;
import com.setupsworks.meno.modules.catalog.repository.ItemQueries;
import com.setupsworks.meno.modules.catalog.repository.ItemDefaultsStore;
import com.setupsworks.meno.modules.tenancy.api.WarehouseDirectory;
import com.setupsworks.meno.modules.catalog.repository.ItemStore;
import com.setupsworks.meno.modules.catalog.repository.StorageConditionStore;
import com.setupsworks.meno.modules.catalog.repository.UnitStore;
import com.setupsworks.meno.modules.catalog.service.ItemEditService.ItemDetail;
import com.setupsworks.meno.modules.catalog.service.ItemListService.ManufacturerOption;
import com.setupsworks.meno.modules.catalog.service.ItemListService.ScheduleOption;
import com.setupsworks.meno.modules.catalog.service.ItemProfileService.ItemProfile;
import com.setupsworks.meno.modules.party.api.SupplierLookup;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Add medicine (/masters/items/new, CAT-01, CAT-02, CAT-03, CAT-04, CAT-14, CAT-25, {@code catalog.item.manage}): one
 * transaction stores the medicine with its identity, control and tax fields, adds its barcodes (typed, scanned, or one
 * generated for the pharmacy's own label), and audits it. The manufacturer is picked by name or added, like Edit medicine.
 *
 * <p>Rules are the builder's, Prakalya to confirm (see the catalog AGENTS.md): only the name is required (schedule, Rx,
 * HSN and GST stay empty until a pharmacist / the accountant confirms them, like the import); the PHARMA department is
 * always batch-enabled; GST comes from the HSN mapping, and only a non-pharma medicine whose HSN has no mapping may carry
 * its own rate; a loose unit needs a pack unit and a conversion between them.
 */
@Service
public class ItemAddService {

    public static final String DUPLICATE_MESSAGE = "A medicine with this name and pack already exists.";

    private final ItemStore store;
    private final ItemQueries queries;
    private final ItemProfileQueries profileQueries;
    private final ItemEditService edits;
    private final ItemProfileService profiles;
    private final BarcodeService barcodes;
    private final BarcodeProperties barcodeProperties;
    private final CategoryStore categories;
    private final StorageConditionStore storage;
    private final UnitStore units;
    private final UnitConversions conversions;
    private final TaxRateDirectory taxRates;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final SupplierLookup suppliers;
    private final ItemDefaultsStore defaultsStore;
    private final WarehouseDirectory warehouses;
    private final ItemImageProperties imageProperties;
    private final ItemMastersService masters;

    ItemAddService(ItemStore store, ItemQueries queries, ItemProfileQueries profileQueries, ItemEditService edits,
            ItemProfileService profiles, BarcodeService barcodes, BarcodeProperties barcodeProperties,
            CategoryStore categories, StorageConditionStore storage, UnitStore units, UnitConversions conversions,
            TaxRateDirectory taxRates, PermissionChecker permissions, AuditRecorder audit, Clock clock,
            SupplierLookup suppliers, ItemDefaultsStore defaultsStore, WarehouseDirectory warehouses,
            ItemImageProperties imageProperties, ItemMastersService masters) {
        this.masters = masters;
        this.imageProperties = imageProperties;
        this.warehouses = warehouses;
        this.suppliers = suppliers;
        this.defaultsStore = defaultsStore;
        this.store = store;
        this.queries = queries;
        this.profileQueries = profileQueries;
        this.edits = edits;
        this.profiles = profiles;
        this.barcodes = barcodes;
        this.barcodeProperties = barcodeProperties;
        this.categories = categories;
        this.storage = storage;
        this.units = units;
        this.conversions = conversions;
        this.taxRates = taxRates;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    /** What the form picks from (rule 13: all of it from the API). */
    public record AddOptions(List<ManufacturerOption> manufacturers, List<String> dosageForms,
            List<ScheduleOption> schedules, List<Option> departments, List<Option> natures,
            List<CategoryOption> categories, List<CategoryOption> therapeuticClasses,
            List<NamedOption> storageConditions, List<UnitOption> units, List<TaxRateOption> taxRates,
            int maxBarcodes, int maxImages, long maxImageBytes) {
    }

    public record NamedOption(UUID id, String name) {
    }

    /** {@code parentId} is null for a top-level group; the list is top level first, sub-groups under their parent. */
    public record CategoryOption(UUID id, String name, UUID parentId) {
    }

    public record UnitOption(UUID id, String code, String name, boolean allowsDecimal) {
    }

    public record TaxRateOption(UUID id, String rate, String cess, String label) {
    }

    /** The GST of an HSN today ({@code mapped} false when it has none). */
    public record HsnTax(String hsn, boolean mapped, UUID taxRateId, String rate, String cess, LocalDate validFrom) {
    }

    /** Every value of the new medicine (text already trimmed, blank = null by the controller). */
    public record NewItem(String code, String name, String printName, String brand, String genericName,
            String composition, String manufacturerName, String dosageForm, String packType, BigDecimal packQuantity,
            String packLabel, String schedule, Boolean rxRequired, String hsnCode, boolean active, String department,
            String nature, UUID categoryId, UUID therapeuticClassId, UUID storageConditionId, UUID packUnitId,
            UUID looseUnitId, UUID taxRateId, boolean taxInclusive, Integer shelfLifeMonths, Integer warrantyMonths,
            boolean barcodeEnabled, boolean batchEnabled, String remarks, List<String> barcodes,
            boolean generateBarcode, String referenceId, String marketedBy) {

        NewItem withMasters(UUID category, UUID therapeuticClass, UUID packUnit) {
            return new NewItem(code, name, printName, brand, genericName, composition, manufacturerName, dosageForm,
                    packType, packQuantity, packLabel, schedule, rxRequired, hsnCode, active, department, nature,
                    category, therapeuticClass, storageConditionId, packUnit, looseUnitId, taxRateId, taxInclusive,
                    shelfLifeMonths, warrantyMonths, barcodeEnabled, batchEnabled, remarks, barcodes, generateBarcode,
                    referenceId, marketedBy);
        }
    }

    /** Groups and unit given by name because they may not exist yet; each is used only when its id is not given. */
    public record MasterNames(String category, String therapeuticClass, String packUnit) {

        static final MasterNames NONE = new MasterNames(null, null, null);
    }

    /** The saved medicine, its profile (GST in force, barcodes) and its version (= the ETag). */
    public record Created(ItemDetail item, ItemProfile profile) {
    }

    @Transactional(readOnly = true)
    public AddOptions options() {
        permissions.require(ItemEditService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        ItemEditService.ItemFormOptions base = edits.formOptions();
        List<CategoryOption> top = categories.list(tenantId, "CATEGORY", true).stream()
                .map(c -> new CategoryOption(c.id(), c.name(), c.parentId())).toList();
        List<CategoryOption> classes = categories.list(tenantId, "THERAPEUTIC_CLASS", true).stream()
                .map(c -> new CategoryOption(c.id(), c.name(), c.parentId())).toList();
        return new AddOptions(base.manufacturers(), base.dosageForms(), base.schedules(),
                profileQueries.list("item_department"), profileQueries.list("item_nature"), top, classes,
                storage.list(tenantId, true).stream().map(s -> new NamedOption(s.id(), s.values().name())).toList(),
                units.page(tenantId, null, true, 0, 500).rows().stream().map(u -> new UnitOption(u.id(),
                        u.values().code(), u.values().name(), u.values().allowsDecimal())).toList(),
                taxRates.inForce(profiles.today()).stream().map(r -> new TaxRateOption(r.id(), r.rate().toPlainString(),
                        r.cess().toPlainString(), r.rate().toPlainString() + "%"
                                + (r.cess().signum() > 0 ? " + " + r.cess().toPlainString() + "% cess" : ""))).toList(),
                barcodeProperties.maxPerItem(), imageProperties.maxPerItem(), imageProperties.maxBytes());
    }

    /** Where a filled value came from: the id's prefix says which list (DrugDB ids start DDID, the bundled list SEED). */
    private static String referenceSource(String referenceId) {
        return referenceId.startsWith("SEED") ? "SEED" : "DRUGDB";
    }

    /** The GST an HSN carries today, so the form shows it instead of asking for it. */
    @Transactional(readOnly = true)
    public HsnTax hsnTax(String hsn) {
        permissions.require(ItemEditService.MANAGE);
        return taxRates.forHsn(hsn, profiles.today())
                .map(r -> new HsnTax(hsn, true, r.id(), r.rate().toPlainString(), r.cess().toPlainString(), r.validFrom()))
                .orElse(new HsnTax(hsn, false, null, null, null, null));
    }

    /** A new medicine without price or stock defaults (the importer). */
    @Transactional
    public Created create(NewItem n) {
        return create(n, null, MasterNames.NONE);
    }

    /** Masters the medicine names that don't exist yet are added in this transaction ({@link ItemMastersService}). */
    @Transactional
    public Created create(NewItem typedItem, ItemDefaultsRules.Typed typedDefaults, MasterNames names) {
        permissions.require(ItemEditService.MANAGE);
        NewItem n = typedItem.withMasters(
                typedItem.categoryId() != null || names.category() == null ? typedItem.categoryId()
                        : masters.category(CategoryService.KIND_CATEGORY, names.category()),
                typedItem.therapeuticClassId() != null || names.therapeuticClass() == null
                        ? typedItem.therapeuticClassId()
                        : masters.category(CategoryService.KIND_THERAPEUTIC_CLASS, names.therapeuticClass()),
                typedItem.packUnitId() != null || names.packUnit() == null ? typedItem.packUnitId()
                        : masters.unit(names.packUnit()));
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();

        String schedule = n.schedule() == null ? null : n.schedule().toUpperCase(Locale.ROOT);
        if (schedule != null && queries.schedules().stream().noneMatch(s -> s[0].equals(schedule))) {
            throw new MenoException(HttpStatus.BAD_REQUEST, "CATALOG_SCHEDULE_UNKNOWN",
                    ItemFieldRules.SCHEDULE_UNKNOWN_MESSAGE);
        }
        if (n.packQuantity() != null && n.packQuantity().signum() <= 0) {
            throw new MenoException(HttpStatus.BAD_REQUEST, "CATALOG_PACK_QUANTITY_INVALID",
                    ItemFieldRules.PACK_QUANTITY_INVALID_MESSAGE);
        }
        ItemStore.Extras extras = extras(tenantId, n);
        List<BarcodeRules.Parsed> typed = typedBarcodes(n);
        var defaults = ItemDefaultsRules.check(typedDefaults);
        if (defaults != null) {
            for (UUID supplier : defaults.preferredSupplierIds()) {
                if (suppliers.find(tenantId, supplier).filter(s -> s.active()).isEmpty()) {
                    throw bad("CATALOG_PREFERRED_SUPPLIER_INVALID", "Choose one of your active suppliers.");
                }
            }
            for (UUID warehouse : java.util.stream.Stream.of(defaults.defaultInWarehouseId(), defaults.defaultOutWarehouseId())
                    .filter(Objects::nonNull).toList()) {
                if (warehouses.find(tenantId, warehouse).filter(w -> w.active()).isEmpty()) {
                    throw bad("CATALOG_DEFAULT_WAREHOUSE_INVALID", "Choose one of your active warehouses.");
                }
            }
        }

        if (n.code() != null && store.codeTaken(tenantId, n.code(), new UUID(0, 0))) {
            throw new MenoException(HttpStatus.CONFLICT, "CATALOG_ITEM_CODE_TAKEN", ItemFieldRules.CODE_TAKEN_MESSAGE);
        }
        if (store.namePackTaken(tenantId, n.name(), n.packType(), n.packQuantity(), n.packLabel())) {
            throw new MenoException(HttpStatus.CONFLICT, "CATALOG_ITEM_DUPLICATE", DUPLICATE_MESSAGE);
        }

        UUID manufacturerId = null;
        String manufacturerName = null;
        if (n.manufacturerName() != null) {
            ItemStore.Manufacturer m = masters.manufacturer(n.manufacturerName());
            manufacturerId = m.id();
            manufacturerName = m.name();
        }
        masters.brand(n.brand(), manufacturerId, n.marketedBy());
        if (n.referenceId() != null && n.composition() != null) {
            // Only the reference's composition has a known shape; free text would put noise in the salt master.
            masters.composition(n.composition());
        }

        ItemStore.Values values = new ItemStore.Values(n.code(), n.name(), n.printName(), n.brand(), n.genericName(),
                n.composition(), manufacturerId, n.dosageForm(), n.packType(), n.packQuantity(), n.packLabel(),
                schedule, n.rxRequired(), n.hsnCode(), n.active(), n.marketedBy());
        UUID id = Uuids.v7();
        try {
            store.insert(tenantId, id, values, extras, userId, now);
        } catch (DuplicateKeyException e) {
            throw new MenoException(HttpStatus.CONFLICT, "CATALOG_ITEM_CODE_TAKEN", ItemFieldRules.CODE_TAKEN_MESSAGE);
        }
        if (n.referenceId() != null) {
            // Filled from the medicine reference (CAT-24): remember where the values came from (INT-11).
            store.markReference(tenantId, id, referenceSource(n.referenceId()), n.referenceId(), now);
        }
        Map<String, Object> after = ItemEditService.auditValues(values, manufacturerName);
        after.putAll(extraAudit(tenantId, extras));
        if (n.referenceId() != null) {
            after.put("source", referenceSource(n.referenceId()));
            after.put("sourceId", n.referenceId());
        }
        if (defaults != null) {
            defaultsStore.save(tenantId, id, defaults, userId, now);
            after.put("purchaseDiscountPct", defaults.purchaseDiscountPct());
            after.put("saleDiscountPct", defaults.saleDiscountPct());
            after.put("maxDiscountPct", defaults.maxDiscountPct());
            after.put("minMarkupPct", defaults.minMarkupPct());
            after.put("maxMarkupPct", defaults.maxMarkupPct());
            after.put("commissionPct", defaults.commissionPct());
            after.put("leadTimeDays", defaults.leadTimeDays());
            after.put("preferredSuppliers", defaults.preferredSupplierIds().size());
            after.put("defaultInWarehouseId", defaults.defaultInWarehouseId());
            after.put("defaultOutWarehouseId", defaults.defaultOutWarehouseId());
        }
        after.values().removeIf(Objects::isNull);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.ITEM, id, "Added medicine " + n.name()).after(after));

        for (BarcodeRules.Parsed b : typed) {
            barcodes.addTo(tenantId, id, n.name(), b.code());
        }
        if (n.generateBarcode()) {
            barcodes.generateFor(tenantId, id, n.name());
        }
        ItemDetail detail = ItemEditService.detail(store.find(tenantId, id, false).orElseThrow(ItemEditService::notFound),
                queries.schedules());
        return new Created(detail, profiles.build(tenantId, id));
    }

    /** Checks the identity, control and tax fields against the masters and builds what is stored. */
    private ItemStore.Extras extras(UUID tenantId, NewItem n) {
        String department = n.department() == null ? null : n.department().toUpperCase(Locale.ROOT);
        if (department != null && profileQueries.list("item_department").stream().noneMatch(o -> o.code().equals(department))) {
            throw bad("CATALOG_DEPARTMENT_UNKNOWN", "Choose a department from the list.");
        }
        String nature = n.nature() == null ? "GOODS" : n.nature().toUpperCase(Locale.ROOT);
        if (profileQueries.list("item_nature").stream().noneMatch(o -> o.code().equals(nature))) {
            throw bad("CATALOG_NATURE_UNKNOWN", "Choose a nature of product from the list.");
        }
        if ("PHARMA".equals(department) && !n.batchEnabled()) {
            throw new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_ITEM_BATCH_REQUIRED",
                    "Pharma medicines are always tracked by batch.");
        }
        if (n.categoryId() != null) {
            checkCategory(tenantId, n.categoryId(), "CATEGORY", "CATALOG_CATEGORY_NOT_FOUND",
                    "Choose one of your active categories.");
        }
        if (n.therapeuticClassId() != null) {
            checkCategory(tenantId, n.therapeuticClassId(), "THERAPEUTIC_CLASS", "CATALOG_CLASS_NOT_FOUND",
                    "Choose one of your active therapeutic classes.");
        }
        if (n.storageConditionId() != null
                && storage.find(tenantId, n.storageConditionId(), false).filter(s -> s.values().active()).isEmpty()) {
            throw bad("CATALOG_STORAGE_NOT_FOUND", "Choose one of your active storage conditions.");
        }
        checkUnits(tenantId, n);
        checkTax(n, department);
        return new ItemStore.Extras(department, nature, n.categoryId(), n.therapeuticClassId(), n.storageConditionId(),
                n.packUnitId(), n.looseUnitId(), n.taxRateId(), n.taxInclusive(), n.shelfLifeMonths(),
                n.warrantyMonths(), n.barcodeEnabled(), n.batchEnabled(), n.remarks());
    }

    private void checkCategory(UUID tenantId, UUID id, String kind, String code, String message) {
        if (categories.find(tenantId, id, false).filter(c -> c.kind().equals(kind) && c.active()).isEmpty()) {
            throw bad(code, message);
        }
    }

    private void checkUnits(UUID tenantId, NewItem n) {
        for (UUID unitId : new UUID[] { n.packUnitId(), n.looseUnitId() }) {
            if (unitId != null && units.find(tenantId, unitId, false).filter(u -> u.values().active()).isEmpty()) {
                throw bad("CATALOG_UNIT_NOT_FOUND", "Choose one of your active units.");
            }
        }
        if (n.looseUnitId() == null) {
            return;
        }
        if (n.packUnitId() == null) {
            throw new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_ITEM_UNIT_PACK_REQUIRED",
                    "Choose the pack unit before the loose unit.").setProperty("field", "packUnitId");
        }
        if (n.packUnitId().equals(n.looseUnitId())) {
            throw new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_ITEM_UNIT_SAME",
                    "The loose unit must be different from the pack unit.").setProperty("field", "looseUnitId");
        }
        if (conversions.factor(n.packUnitId(), n.looseUnitId()).isEmpty()) {
            throw new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_ITEM_UNIT_NO_CONVERSION",
                    "There is no conversion from the pack unit to the loose unit. Add it under Unit conversion first.")
                    .setProperty("field", "looseUnitId");
        }
    }

    /** GST: the HSN's mapping wins; only a non-pharma medicine without one may carry its own rate (CAT-14). */
    private void checkTax(NewItem n, String department) {
        if (n.taxRateId() == null) {
            return;
        }
        if (n.hsnCode() != null && taxRates.forHsn(n.hsnCode(), profiles.today()).isPresent()) {
            throw new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_ITEM_TAX_FROM_HSN",
                    "This HSN already has a GST rate, so the medicine takes that one.").setProperty("field", "taxRateId");
        }
        if (department == null || "PHARMA".equals(department)) {
            throw new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_ITEM_OWN_GST_NOT_ALLOWED",
                    "Pharma medicines take their GST rate from the HSN code. Choose a non-pharma department to set its own rate.")
                    .setProperty("field", "taxRateId");
        }
        LocalDate today = profiles.today();
        boolean inForce = taxRates.rate(n.taxRateId())
                .filter(r -> !r.validFrom().isAfter(today) && (r.validTo() == null || !r.validTo().isBefore(today)))
                .isPresent();
        if (!inForce) {
            throw bad("TAX_RATE_NOT_FOUND", "Choose one of your GST rates in force today.").setProperty("field", "taxRateId");
        }
    }

    private List<BarcodeRules.Parsed> typedBarcodes(NewItem n) {
        List<BarcodeRules.Parsed> parsed = new ArrayList<>();
        for (String raw : n.barcodes() == null ? List.<String>of() : n.barcodes()) {
            BarcodeRules.Parsed p = BarcodeService.parse(raw);
            if (parsed.stream().anyMatch(x -> x.code().equalsIgnoreCase(p.code()))) {
                throw bad("CATALOG_DUPLICATE_BARCODE", "The barcode " + p.code() + " is listed twice.");
            }
            parsed.add(p);
        }
        if (parsed.size() + (n.generateBarcode() ? 1 : 0) > barcodeProperties.maxPerItem()) {
            throw new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_BARCODE_LIMIT",
                    "A medicine can have up to " + barcodeProperties.maxPerItem() + " barcodes.");
        }
        return parsed;
    }

    /** What the CREATE entry says beyond the Edit medicine fields: names, not ids, and only what is set. */
    private Map<String, Object> extraAudit(UUID tenantId, ItemStore.Extras x) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("department", x.department());
        m.put("nature", "GOODS".equals(x.nature()) ? null : x.nature());
        m.put("category", x.categoryId() == null ? null : categories.find(tenantId, x.categoryId(), false).map(CategoryStore.Row::name).orElse(null));
        m.put("therapeuticClass", x.therapeuticClassId() == null ? null : categories.find(tenantId, x.therapeuticClassId(), false).map(CategoryStore.Row::name).orElse(null));
        m.put("packUnit", x.packUnitId() == null ? null : units.find(tenantId, x.packUnitId(), false).map(u -> u.values().code()).orElse(null));
        m.put("looseUnit", x.looseUnitId() == null ? null : units.find(tenantId, x.looseUnitId(), false).map(u -> u.values().code()).orElse(null));
        m.put("ownGstRate", x.taxRateId() == null ? null : taxRates.rate(x.taxRateId()).map(r -> r.rate().toPlainString()).orElse(null));
        m.put("taxInclusive", x.taxInclusive() ? true : null);
        m.put("shelfLifeMonths", x.shelfLifeMonths());
        m.put("warrantyMonths", x.warrantyMonths());
        m.put("barcodeEnabled", x.barcodeEnabled() ? null : false);
        m.put("batchEnabled", x.batchEnabled() ? null : false);
        m.put("remarks", x.remarks());
        return m;
    }

    private static MenoException bad(String code, String message) {
        return new MenoException(HttpStatus.BAD_REQUEST, code, message);
    }
}
