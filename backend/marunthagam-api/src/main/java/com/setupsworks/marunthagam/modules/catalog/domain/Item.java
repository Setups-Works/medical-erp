package com.setupsworks.marunthagam.modules.catalog.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.Formula;

/**
 * A medicine (CAT-01). Never deleted: it is made inactive, flagged discontinued (it then stays active and listed) or
 * merged into another one, after which it is only kept for history.
 */
@Entity
@BatchSize(size = 100)
@Table(name = "item")
public class Item extends TenantScopedEntity {

    public static final String SOURCE_MANUAL = "MANUAL";

    private String code;

    @Column(nullable = false)
    private String name;

    @Column(name = "print_name")
    private String printName;

    private String brand;

    @Column(name = "generic_name")
    private String genericName;

    private String composition;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "manufacturer_id")
    private Manufacturer manufacturer;

    @Column(name = "marketed_by")
    private String marketedBy;

    @Column(name = "dosage_form")
    private String dosageForm;

    @Column(name = "pack_type")
    private String packType;

    @Column(name = "pack_quantity", precision = 14, scale = 3)
    private BigDecimal packQuantity;

    @Column(name = "pack_label")
    private String packLabel;

    /** A code of the platform list {@code drug_schedule}; null until a pharmacist confirms it. */
    private String schedule;

    /** Null until a pharmacist confirms it. */
    @Column(name = "rx_required")
    private Boolean rxRequired;

    @Column(name = "hsn_code")
    private String hsnCode;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    /** Where the values came from (INT-11): MANUAL also covers what was typed or imported. */
    @Column(nullable = false)
    private String source;

    @Column(name = "source_id")
    private String sourceId;

    @Column(name = "source_fetched_at")
    private Instant sourceFetchedAt;

    private String department;

    @Column(nullable = false)
    private String nature;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private Category category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "therapeutic_class_id")
    private Category therapeuticClass;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "storage_condition_id")
    private StorageCondition storageCondition;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "pack_unit_id")
    private Unit packUnit;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "loose_unit_id")
    private Unit looseUnit;

    /** The medicine's own GST rate row (taxation module), used only while its HSN has none (CAT-14). */
    @Column(name = "tax_rate_id")
    private UUID taxRateId;

    @Column(name = "tax_inclusive", nullable = false)
    private boolean taxInclusive;

    @Column(name = "shelf_life_months")
    private Integer shelfLifeMonths;

    @Column(name = "warranty_months")
    private Integer warrantyMonths;

    @Column(name = "barcode_enabled", nullable = false)
    private boolean barcodeEnabled;

    @Column(name = "batch_enabled", nullable = false)
    private boolean batchEnabled;

    private String remarks;

    @Column(name = "purchase_discount_pct", precision = 5, scale = 2)
    private BigDecimal purchaseDiscountPct;

    @Column(name = "sale_discount_pct", precision = 5, scale = 2)
    private BigDecimal saleDiscountPct;

    @Column(name = "max_discount_pct", precision = 5, scale = 2)
    private BigDecimal maxDiscountPct;

    @Column(name = "min_markup_pct", precision = 7, scale = 2)
    private BigDecimal minMarkupPct;

    @Column(name = "max_markup_pct", precision = 7, scale = 2)
    private BigDecimal maxMarkupPct;

    @Column(name = "commission_pct", precision = 5, scale = 2)
    private BigDecimal commissionPct;

    @Column(name = "lead_time_days")
    private Integer leadTimeDays;

    @Column(name = "default_in_warehouse_id")
    private UUID defaultInWarehouseId;

    @Column(name = "default_out_warehouse_id")
    private UUID defaultOutWarehouseId;

    @Column(name = "discontinued_at")
    private LocalDate discontinuedAt;

    @Column(name = "discontinued_reason")
    private String discontinuedReason;

    /** The medicine suggested instead of this discontinued one. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "replacement_item_id")
    private Item replacement;

    /** Set when this medicine was merged into another: it is then inactive and can't be changed. */
    @Column(name = "merged_into_id")
    private UUID mergedIntoId;

    /** The same column, to read the survivor's name; empty in the transaction that merges. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "merged_into_id", insertable = false, updatable = false)
    private Item mergedInto;

    @Column(name = "merged_at")
    private Instant mergedAt;

    @Column(name = "merged_by")
    private UUID mergedBy;

    /** Name, brand, generic name, composition and code in lower case; made by the database, for queries. */
    @Column(name = "search_text", insertable = false, updatable = false)
    private String searchText;

    /** The normalised salts and strengths; made by the database, null without a readable composition. */
    @Column(name = "composition_key", insertable = false, updatable = false)
    private String compositionKey;

    /** The name in lower case with single spaces; for queries only, empty on a medicine not read back yet. */
    @Formula("lower(regexp_replace(btrim(name), '\\s+', ' ', 'g'))")
    private String nameKey;

    /** The brand text, normalised like {@link Brand}'s name (medicines are not linked to brands). */
    @Formula("lower(regexp_replace(btrim(brand), '\\s+', ' ', 'g'))")
    private String brandKey;

    protected Item() {
    }

    public Item(UUID tenantId, ItemDetails details, ItemGroups groups, ItemProductFields fields, UUID by, Instant now) {
        super(tenantId, by, now);
        set(details, groups);
        this.source = SOURCE_MANUAL;
        this.department = fields.department();
        this.nature = fields.nature();
        this.storageCondition = fields.storageCondition();
        this.looseUnit = fields.looseUnit();
        this.taxRateId = fields.taxRateId();
        this.taxInclusive = fields.taxInclusive();
        this.shelfLifeMonths = fields.shelfLifeMonths();
        this.warrantyMonths = fields.warrantyMonths();
        this.barcodeEnabled = fields.barcodeEnabled();
        this.batchEnabled = fields.batchEnabled();
        this.remarks = fields.remarks();
    }

    /** For a medicine being added: its values were filled from the medicine reference (CAT-24). */
    public void filledFrom(String source, String sourceId, Instant fetchedAt) {
        this.source = source;
        this.sourceId = sourceId;
        this.sourceFetchedAt = fetchedAt.truncatedTo(ChronoUnit.MICROS);
    }

    /** For a medicine being added. The preferred suppliers are rows of their own. */
    public void startWith(ItemDefaults d) {
        this.purchaseDiscountPct = d.purchaseDiscountPct();
        this.saleDiscountPct = d.saleDiscountPct();
        this.maxDiscountPct = d.maxDiscountPct();
        this.minMarkupPct = d.minMarkupPct();
        this.maxMarkupPct = d.maxMarkupPct();
        this.commissionPct = d.commissionPct();
        this.leadTimeDays = d.leadTimeDays();
        this.defaultInWarehouseId = d.defaultInWarehouseId();
        this.defaultOutWarehouseId = d.defaultOutWarehouseId();
    }

    /** The whole set of values. Call it only when something differs: it always raises the version. */
    public void change(ItemDetails details, ItemGroups groups, UUID by, Instant now) {
        set(details, groups);
        touched(by, now);
    }

    /**
     * The bulk update: only the given fields, null clearing one. Call it only when something differs.
     * {@code group} is the category named in {@code values}, null for none.
     */
    public void change(Map<BulkItemField, String> values, Category group, UUID by, Instant now) {
        values.forEach((field, value) -> {
            switch (field) {
                case HSN_CODE -> this.hsnCode = value;
                case BRAND -> this.brand = value;
                case DOSAGE_FORM -> this.dosageForm = value;
                case CATEGORY -> this.category = group;
                case MAX_DISCOUNT -> this.maxDiscountPct = value == null ? null : new BigDecimal(value).setScale(2);
            }
        });
        touched(by, now);
    }

    /** The value as a person reads it: the category by name, the discount without trailing zeros. */
    public String valueOf(BulkItemField field) {
        return switch (field) {
            case HSN_CODE -> hsnCode;
            case BRAND -> brand;
            case DOSAGE_FORM -> dosageForm;
            case CATEGORY -> category == null ? null : category.path();
            case MAX_DISCOUNT -> maxDiscountPct == null ? null : maxDiscountPct.stripTrailingZeros().toPlainString();
        };
    }

    /** Sets the flag, or changes its date, reason or replacement (null for none). */
    public void discontinue(LocalDate at, String reason, Item replacement, UUID by, Instant now) {
        this.discontinuedAt = at;
        this.discontinuedReason = reason;
        this.replacement = replacement;
        touched(by, now);
    }

    public void resume(UUID by, Instant now) {
        discontinue(null, null, null, by, now);
    }

    /** Makes this medicine inactive for good and points it at the survivor, which also gets a new version. */
    public void mergeInto(Item survivor, UUID by, Instant now) {
        this.active = false;
        this.mergedIntoId = survivor.getId();
        this.mergedAt = now.truncatedTo(ChronoUnit.MICROS);
        this.mergedBy = by;
        touched(by, now);
        survivor.touched(by, now); // a stale read of it then can't be saved over the merge
    }

    public ItemDetails details() {
        return new ItemDetails(code, name, printName, brand, genericName, composition, manufacturer, dosageForm,
                packType, packQuantity, packLabel, schedule, rxRequired, hsnCode, active, marketedBy);
    }

    public ItemGroups groups() {
        return new ItemGroups(category, therapeuticClass, packUnit);
    }

    /** {@code supplierIds}: the medicine's {@link PreferredSupplier} rows in rank order. */
    public ItemDefaults defaults(List<UUID> supplierIds) {
        return new ItemDefaults(purchaseDiscountPct, saleDiscountPct, maxDiscountPct, minMarkupPct, maxMarkupPct,
                commissionPct, leadTimeDays, supplierIds, defaultInWarehouseId, defaultOutWarehouseId);
    }

    private void set(ItemDetails d, ItemGroups g) {
        this.code = d.code();
        this.name = d.name();
        this.printName = d.printName();
        this.brand = d.brand();
        this.genericName = d.genericName();
        this.composition = d.composition();
        this.manufacturer = d.manufacturer();
        this.dosageForm = d.dosageForm();
        this.packType = d.packType();
        this.packQuantity = d.packQuantity();
        this.packLabel = d.packLabel();
        this.schedule = d.schedule();
        this.rxRequired = d.rxRequired();
        this.hsnCode = d.hsnCode();
        this.active = d.active();
        this.marketedBy = d.marketedBy();
        this.category = g.category();
        this.therapeuticClass = g.therapeuticClass();
        this.packUnit = g.packUnit();
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getPrintName() {
        return printName;
    }

    public String getBrand() {
        return brand;
    }

    public String getGenericName() {
        return genericName;
    }

    public String getComposition() {
        return composition;
    }

    public Manufacturer getManufacturer() {
        return manufacturer;
    }

    public String getMarketedBy() {
        return marketedBy;
    }

    public String getDosageForm() {
        return dosageForm;
    }

    public String getPackType() {
        return packType;
    }

    public BigDecimal getPackQuantity() {
        return packQuantity;
    }

    public String getPackLabel() {
        return packLabel;
    }

    public String getSchedule() {
        return schedule;
    }

    public Boolean getRxRequired() {
        return rxRequired;
    }

    public String getHsnCode() {
        return hsnCode;
    }

    public boolean isActive() {
        return active;
    }

    public String getSource() {
        return source;
    }

    public String getDepartment() {
        return department;
    }

    public String getNature() {
        return nature;
    }

    public Category getCategory() {
        return category;
    }

    public Category getTherapeuticClass() {
        return therapeuticClass;
    }

    public StorageCondition getStorageCondition() {
        return storageCondition;
    }

    public Unit getPackUnit() {
        return packUnit;
    }

    public Unit getLooseUnit() {
        return looseUnit;
    }

    public UUID getTaxRateId() {
        return taxRateId;
    }

    public boolean isTaxInclusive() {
        return taxInclusive;
    }

    public Integer getShelfLifeMonths() {
        return shelfLifeMonths;
    }

    public Integer getWarrantyMonths() {
        return warrantyMonths;
    }

    public boolean isBarcodeEnabled() {
        return barcodeEnabled;
    }

    public boolean isBatchEnabled() {
        return batchEnabled;
    }

    public String getRemarks() {
        return remarks;
    }

    public BigDecimal getMaxDiscountPct() {
        return maxDiscountPct;
    }

    public boolean isDiscontinued() {
        return discontinuedAt != null;
    }

    public LocalDate getDiscontinuedAt() {
        return discontinuedAt;
    }

    public String getDiscontinuedReason() {
        return discontinuedReason;
    }

    public Item getReplacement() {
        return replacement;
    }

    public UUID getMergedIntoId() {
        return mergedIntoId;
    }

    public Item getMergedInto() {
        return mergedInto;
    }

    public Instant getMergedAt() {
        return mergedAt;
    }

    public String getCompositionKey() {
        return compositionKey;
    }
}
