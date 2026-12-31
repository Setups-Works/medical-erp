package com.setupsworks.marunthagam.modules.catalog.service;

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
import java.util.stream.Stream;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.marunthagam.modules.catalog.api.UnitConversions;
import com.setupsworks.marunthagam.modules.catalog.domain.BarcodeRules;
import com.setupsworks.marunthagam.modules.catalog.domain.Category;
import com.setupsworks.marunthagam.modules.catalog.domain.Item;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemDefaults;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemDetails;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemGroups;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemProductFields;
import com.setupsworks.marunthagam.modules.catalog.domain.Manufacturer;
import com.setupsworks.marunthagam.modules.catalog.domain.PreferredSupplier;
import com.setupsworks.marunthagam.modules.catalog.domain.StorageCondition;
import com.setupsworks.marunthagam.modules.catalog.domain.Unit;
import com.setupsworks.marunthagam.modules.catalog.dto.request.CreateItemRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemAddOptionsResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemCreatedResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemFormOptionsResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.OptionResponse;
import com.setupsworks.marunthagam.modules.catalog.mapper.ItemMapper;
import com.setupsworks.marunthagam.modules.catalog.repository.CategoryRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemSpecifications;
import com.setupsworks.marunthagam.modules.catalog.repository.PreferredSupplierRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.StorageConditionRepository;
import com.setupsworks.marunthagam.modules.catalog.repository.UnitRepository;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.WarehouseDirectory;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Add medicine (/masters/items/new, CAT-01, CAT-02, CAT-03, CAT-04, CAT-14, CAT-25): one transaction stores the medicine
 * with its identity, control and tax fields, adds its barcodes (typed, scanned, or one generated for the pharmacy's own
 * label), and audits it. The controller checks the permission. Masters the medicine names that don't exist yet are added
 * with it ({@link ItemMastersService}).
 *
 * <p>Rules are the builder's, Prakalya to confirm (see the catalog AGENTS.md): only the name is required (schedule, Rx,
 * HSN and GST stay empty until a pharmacist / the accountant confirms them, like the import); the PHARMA department is
 * always batch-enabled; GST comes from the HSN mapping, and only a non-pharma medicine whose HSN has no mapping may carry
 * its own rate; a loose unit needs a pack unit and a conversion between them.
 */
@Service
public class ItemAddService {

    private static final String DUPLICATE_MESSAGE = "A medicine with this name and pack already exists.";
    private static final String PHARMA = "PHARMA";
    private static final Limit MAX_UNITS = Limit.of(500);

    private final ItemRepository items;
    private final PreferredSupplierRepository preferredSuppliers;
    private final CategoryRepository categories;
    private final StorageConditionRepository storage;
    private final UnitRepository units;
    private final ItemMastersService masters;
    private final ItemEditService edits;
    private final ItemProfileService profiles;
    private final BarcodeService barcodes;
    private final BarcodeProperties barcodeProperties;
    private final ItemImageProperties imageProperties;
    private final DrugScheduleList schedules;
    private final LookupLists lookups;
    private final UnitConversions conversions;
    private final TaxRateDirectory taxRates;
    private final SupplierLookup suppliers;
    private final WarehouseDirectory warehouses;
    private final ItemMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    ItemAddService(ItemRepository items, PreferredSupplierRepository preferredSuppliers, CategoryRepository categories,
            StorageConditionRepository storage, UnitRepository units, ItemMastersService masters,
            ItemEditService edits, ItemProfileService profiles, BarcodeService barcodes,
            BarcodeProperties barcodeProperties, ItemImageProperties imageProperties, DrugScheduleList schedules,
            LookupLists lookups, UnitConversions conversions, TaxRateDirectory taxRates, SupplierLookup suppliers,
            WarehouseDirectory warehouses, ItemMapper mapper, AuditRecorder audit, Clock clock) {
        this.items = items;
        this.preferredSuppliers = preferredSuppliers;
        this.categories = categories;
        this.storage = storage;
        this.units = units;
        this.masters = masters;
        this.edits = edits;
        this.profiles = profiles;
        this.barcodes = barcodes;
        this.barcodeProperties = barcodeProperties;
        this.imageProperties = imageProperties;
        this.schedules = schedules;
        this.lookups = lookups;
        this.conversions = conversions;
        this.taxRates = taxRates;
        this.suppliers = suppliers;
        this.warehouses = warehouses;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ItemAddOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        ItemFormOptionsResponse base = edits.formOptions();
        List<Category> groups = categories.findTree(tenantId);
        return new ItemAddOptionsResponse(base.manufacturers(), base.dosageForms(), base.schedules(),
                list(ItemProfileService.DEPARTMENT_LIST), list(ItemProfileService.NATURE_LIST),
                groupOptions(groups, CategoryService.KIND_CATEGORY),
                groupOptions(groups, CategoryService.KIND_THERAPEUTIC_CLASS),
                storage.findByStatus(tenantId, true).stream()
                        .map(s -> new ItemAddOptionsResponse.NamedOption(s.getId(), s.getName())).toList(),
                units.findActive(tenantId, MAX_UNITS).stream()
                        .map(u -> new ItemAddOptionsResponse.UnitOption(u.getId(), u.getCode(), u.getName(),
                                u.isAllowsDecimal())).toList(),
                taxRates.inForce(profiles.today()).stream().map(ItemAddService::taxOption).toList(),
                barcodeProperties.maxPerItem(), imageProperties.maxPerItem(), imageProperties.maxBytes());
    }

    @Transactional
    public ItemCreatedResponse create(CreateItemRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        Category namedCategory = r.categoryId() != null ? null
                : masters.group(CategoryService.KIND_CATEGORY, null, ItemTexts.text(r.categoryName()));
        Category namedClass = r.therapeuticClassId() != null ? null
                : masters.group(CategoryService.KIND_THERAPEUTIC_CLASS, null, ItemTexts.text(r.therapeuticClassName()));
        Unit namedPackUnit = r.packUnitId() != null ? null : masters.unit(null, ItemTexts.text(r.packUnitName()));

        String schedule = upper(r.schedule());
        if (schedule != null && !schedules.contains(schedule)) {
            throw ItemTexts.scheduleUnknown();
        }
        BigDecimal packQuantity = ItemTexts.number(r.packQuantity());
        if (packQuantity != null && packQuantity.signum() <= 0) {
            throw ItemTexts.packQuantityInvalid();
        }
        String department = department(r);
        String nature = nature(r);
        boolean batchEnabled = !Boolean.FALSE.equals(r.batchEnabled());
        if (PHARMA.equals(department) && !batchEnabled) {
            throw refused("CATALOG_ITEM_BATCH_REQUIRED", "Pharma medicines are always tracked by batch.");
        }
        Category category = r.categoryId() == null ? namedCategory
                : masters.group(CategoryService.KIND_CATEGORY, r.categoryId(), null);
        Category therapeuticClass = r.therapeuticClassId() == null ? namedClass
                : masters.group(CategoryService.KIND_THERAPEUTIC_CLASS, r.therapeuticClassId(), null);
        StorageCondition storageCondition = storageCondition(tenantId, r.storageConditionId());
        Unit packUnit = r.packUnitId() == null ? namedPackUnit : masters.unit(r.packUnitId(), null);
        Unit looseUnit = masters.unit(r.looseUnitId(), null);
        checkUnits(packUnit, looseUnit);
        String hsn = ItemTexts.text(r.hsnCode());
        checkTax(r.taxRateId(), hsn, department);
        ItemProductFields fields = new ItemProductFields(department, nature, storageCondition, looseUnit,
                r.taxRateId(), Boolean.TRUE.equals(r.taxInclusive()), r.shelfLifeMonths(), r.warrantyMonths(),
                !Boolean.FALSE.equals(r.barcodeEnabled()), batchEnabled, ItemTexts.text(r.remarks()));

        boolean generateBarcode = Boolean.TRUE.equals(r.generateBarcode());
        List<String> typedBarcodes = typedBarcodes(r.barcodes(), generateBarcode);
        ItemDefaults defaults = ItemDefaultsRules.check(r.defaults());
        if (defaults != null) {
            checkCompanies(tenantId, defaults);
        }

        String code = ItemTexts.text(r.code());
        String name = ItemTexts.text(r.name());
        String packType = ItemTexts.text(r.packType());
        String packLabel = ItemTexts.text(r.packLabel());
        if (code != null && items.codeInUse(tenantId, code)) {
            throw ItemTexts.codeTaken();
        }
        if (items.exists(ItemSpecifications.sameNameAndPack(tenantId, name, packType, packQuantity, packLabel))) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "CATALOG_ITEM_DUPLICATE", DUPLICATE_MESSAGE);
        }

        String makerName = ItemTexts.text(r.manufacturerName());
        Manufacturer manufacturer = makerName == null ? null : masters.manufacturer(makerName);
        ItemDetails details = new ItemDetails(code, name, ItemTexts.text(r.printName()), ItemTexts.text(r.brand()),
                ItemTexts.text(r.genericName()), ItemTexts.text(r.composition()), manufacturer,
                ItemTexts.text(r.dosageForm()), packType, packQuantity, packLabel, schedule, r.rxRequired(), hsn,
                !Boolean.FALSE.equals(r.active()), ItemTexts.text(r.marketedBy()));
        masters.brand(details.brand(), manufacturer, details.marketedBy());
        String referenceId = ItemTexts.text(r.referenceId());
        if (referenceId != null && details.composition() != null) {
            // Only the reference's composition has a known shape; free text would put noise in the salt master.
            masters.composition(details.composition());
        }

        UUID by = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        ItemGroups groups = new ItemGroups(category, therapeuticClass, packUnit);
        Item item = new Item(tenantId, details, groups, fields, by, now);
        if (referenceId != null) {
            // Filled from the medicine reference (CAT-24): remember where the values came from (INT-11).
            item.filledFrom(referenceSource(referenceId), referenceId, now);
        }
        if (defaults != null) {
            item.startWith(defaults);
        }
        save(item);
        if (defaults != null) {
            saveSuppliers(item, defaults.preferredSupplierIds(), by, now);
        }

        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.ITEM, item.getId(), "Added medicine " + name)
                .after(auditValues(details, groups, fields, referenceId, defaults)));
        barcodes.addToNewItem(item.getId(), typedBarcodes, generateBarcode);
        return new ItemCreatedResponse(mapper.toResponse(item, schedules.label(schedule)), profiles.of(item));
    }

    // ------------------------------------------------------------------ the form's lists

    private List<OptionResponse> list(String code) {
        return lookups.options(code).stream().map(o -> new OptionResponse(o.code(), o.label())).toList();
    }

    /** The active groups of one kind, in tree order. */
    private static List<ItemAddOptionsResponse.CategoryOption> groupOptions(List<Category> groups, String kind) {
        return groups.stream().filter(c -> c.isActive() && c.getKind().equals(kind))
                .map(c -> new ItemAddOptionsResponse.CategoryOption(c.getId(), c.getName(),
                        c.getParent() == null ? null : c.getParent().getId())).toList();
    }

    private static ItemAddOptionsResponse.TaxRateOption taxOption(TaxRateDirectory.Rate r) {
        String rate = r.rate().toPlainString();
        String cess = r.cess().toPlainString();
        return new ItemAddOptionsResponse.TaxRateOption(r.id(), rate, cess,
                rate + "%" + (r.cess().signum() > 0 ? " + " + cess + "% cess" : ""));
    }

    // ------------------------------------------------------------------ checks

    private String department(CreateItemRequest r) {
        String department = upper(r.department());
        if (department != null && !lookups.contains(ItemProfileService.DEPARTMENT_LIST, department)) {
            throw invalid("CATALOG_DEPARTMENT_UNKNOWN", "Choose a department from the list.");
        }
        return department;
    }

    private String nature(CreateItemRequest r) {
        String nature = upper(r.nature());
        if (nature == null) {
            nature = ItemProductFields.NATURE_GOODS;
        }
        if (!lookups.contains(ItemProfileService.NATURE_LIST, nature)) {
            throw invalid("CATALOG_NATURE_UNKNOWN", "Choose a nature of product from the list.");
        }
        return nature;
    }

    private StorageCondition storageCondition(UUID tenantId, UUID id) {
        return id == null ? null : storage.findByTenantIdAndId(tenantId, id).filter(StorageCondition::isActive)
                .orElseThrow(() -> invalid("CATALOG_STORAGE_NOT_FOUND",
                        "Choose one of your active storage conditions."));
    }

    private void checkUnits(Unit pack, Unit loose) {
        if (loose == null) {
            return;
        }
        if (pack == null) {
            throw refused("CATALOG_ITEM_UNIT_PACK_REQUIRED", "Choose the pack unit before the loose unit.")
                    .setProperty("field", "packUnitId");
        }
        if (pack.getId().equals(loose.getId())) {
            throw refused("CATALOG_ITEM_UNIT_SAME", "The loose unit must be different from the pack unit.")
                    .setProperty("field", "looseUnitId");
        }
        if (conversions.factor(pack.getId(), loose.getId()).isEmpty()) {
            throw refused("CATALOG_ITEM_UNIT_NO_CONVERSION",
                    "There is no conversion from the pack unit to the loose unit. Add it under Unit conversion first.")
                    .setProperty("field", "looseUnitId");
        }
    }

    /** GST: the HSN's mapping wins; only a non-pharma medicine without one may carry its own rate (CAT-14). */
    private void checkTax(UUID taxRateId, String hsn, String department) {
        if (taxRateId == null) {
            return;
        }
        LocalDate today = profiles.today();
        if (hsn != null && taxRates.forHsn(hsn, today).isPresent()) {
            throw refused("CATALOG_ITEM_TAX_FROM_HSN",
                    "This HSN already has a GST rate, so the medicine takes that one.")
                    .setProperty("field", "taxRateId");
        }
        if (department == null || PHARMA.equals(department)) {
            throw refused("CATALOG_ITEM_OWN_GST_NOT_ALLOWED",
                    "Pharma medicines take their GST rate from the HSN code. Choose a non-pharma department to set its own rate.")
                    .setProperty("field", "taxRateId");
        }
        boolean inForce = taxRates.rate(taxRateId)
                .filter(r -> !r.validFrom().isAfter(today) && (r.validTo() == null || !r.validTo().isBefore(today)))
                .isPresent();
        if (!inForce) {
            throw invalid("TAX_RATE_NOT_FOUND", "Choose one of your GST rates in force today.")
                    .setProperty("field", "taxRateId");
        }
    }

    private List<String> typedBarcodes(List<String> raw, boolean generate) {
        List<String> codes = new ArrayList<>();
        for (String text : raw == null ? List.<String>of() : raw) {
            BarcodeRules.Parsed parsed = BarcodeService.parse(text);
            if (codes.stream().anyMatch(parsed.code()::equalsIgnoreCase)) {
                throw invalid("CATALOG_DUPLICATE_BARCODE", "The barcode " + parsed.code() + " is listed twice.");
            }
            codes.add(parsed.code());
        }
        if (codes.size() + (generate ? 1 : 0) > barcodeProperties.maxPerItem()) {
            throw refused("CATALOG_BARCODE_LIMIT",
                    "A medicine can have up to " + barcodeProperties.maxPerItem() + " barcodes.");
        }
        return codes;
    }

    private void checkCompanies(UUID tenantId, ItemDefaults defaults) {
        for (UUID supplier : defaults.preferredSupplierIds()) {
            if (suppliers.find(tenantId, supplier).filter(s -> s.active()).isEmpty()) {
                throw invalid("CATALOG_PREFERRED_SUPPLIER_INVALID", "Choose one of your active suppliers.");
            }
        }
        Stream.of(defaults.defaultInWarehouseId(), defaults.defaultOutWarehouseId()).filter(Objects::nonNull)
                .forEach(warehouse -> {
                    if (warehouses.find(tenantId, warehouse).filter(w -> w.active()).isEmpty()) {
                        throw invalid("CATALOG_DEFAULT_WAREHOUSE_INVALID", "Choose one of your active warehouses.");
                    }
                });
    }

    // ------------------------------------------------------------------ writing

    /** Writes at once, so a code another save took since the check is answered here. */
    private void save(Item item) {
        try {
            items.saveAndFlush(item);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains(ItemEditService.CODE_INDEX)) {
                throw ItemTexts.codeTaken();
            }
            throw e;
        }
    }

    private void saveSuppliers(Item item, List<UUID> supplierIds, UUID by, Instant now) {
        List<PreferredSupplier> rows = new ArrayList<>();
        for (UUID supplier : supplierIds) {
            rows.add(new PreferredSupplier(item, rows.size() + 1, supplier, by, now));
        }
        preferredSuppliers.saveAllAndFlush(rows);
    }

    /** Where a filled value came from: the id's prefix says which list (DrugDB ids start DDID, the bundled list SEED). */
    private static String referenceSource(String referenceId) {
        return referenceId.startsWith("SEED") ? "SEED" : "DRUGDB";
    }

    /** Names, not ids, and only what is set. */
    private Map<String, Object> auditValues(ItemDetails details, ItemGroups groups, ItemProductFields f,
            String referenceId, ItemDefaults d) {
        Map<String, Object> m = new LinkedHashMap<>(ItemTexts.auditValues(details));
        m.put("department", f.department());
        m.put("nature", ItemProductFields.NATURE_GOODS.equals(f.nature()) ? null : f.nature());
        m.putAll(ItemTexts.auditValues(groups));
        m.put("looseUnit", f.looseUnit() == null ? null : f.looseUnit().getCode());
        m.put("ownGstRate", f.taxRateId() == null ? null
                : taxRates.rate(f.taxRateId()).map(r -> r.rate().toPlainString()).orElse(null));
        m.put("taxInclusive", f.taxInclusive() ? true : null);
        m.put("shelfLifeMonths", f.shelfLifeMonths());
        m.put("warrantyMonths", f.warrantyMonths());
        m.put("barcodeEnabled", f.barcodeEnabled() ? null : false);
        m.put("batchEnabled", f.batchEnabled() ? null : false);
        m.put("remarks", f.remarks());
        if (referenceId != null) {
            m.put("source", referenceSource(referenceId));
            m.put("sourceId", referenceId);
        }
        if (d != null) {
            m.put("purchaseDiscountPct", d.purchaseDiscountPct());
            m.put("saleDiscountPct", d.saleDiscountPct());
            m.put("maxDiscountPct", d.maxDiscountPct());
            m.put("minMarkupPct", d.minMarkupPct());
            m.put("maxMarkupPct", d.maxMarkupPct());
            m.put("commissionPct", d.commissionPct());
            m.put("leadTimeDays", d.leadTimeDays());
            m.put("preferredSuppliers", d.preferredSupplierIds().size());
            m.put("defaultInWarehouseId", d.defaultInWarehouseId());
            m.put("defaultOutWarehouseId", d.defaultOutWarehouseId());
        }
        m.values().removeIf(Objects::isNull);
        return m;
    }

    private static String upper(String text) {
        String tidy = ItemTexts.text(text);
        return tidy == null ? null : tidy.toUpperCase(Locale.ROOT);
    }

    private static MarunthagamException invalid(String code, String message) {
        return new MarunthagamException(ErrorKind.INVALID, code, message);
    }

    private static MarunthagamException refused(String code, String message) {
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, code, message);
    }
}
