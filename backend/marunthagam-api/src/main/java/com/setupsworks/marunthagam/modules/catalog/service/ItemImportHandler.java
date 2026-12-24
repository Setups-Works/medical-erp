package com.setupsworks.marunthagam.modules.catalog.service;

import com.setupsworks.marunthagam.modules.imports.api.NewMaster;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import java.util.Map;
import java.time.Instant;
import java.time.Clock;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.domain.ItemFieldRules;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemQueries;
import com.setupsworks.marunthagam.modules.catalog.repository.ItemStore;
import com.setupsworks.marunthagam.modules.imports.api.DuplicateKey;
import com.setupsworks.marunthagam.modules.imports.api.ImportColumn;
import com.setupsworks.marunthagam.modules.imports.api.ImportHandler;
import com.setupsworks.marunthagam.modules.imports.api.ImportRow;
import com.setupsworks.marunthagam.modules.imports.api.ImportRowRejected;
import com.setupsworks.marunthagam.modules.imports.api.RowError;
import com.setupsworks.marunthagam.security.TenantContext;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

import org.springframework.stereotype.Component;

/**
 * The medicine import (PLT-16, /admin/imports?type=items): what a row of the file must satisfy and how it becomes a
 * medicine. Every field rule is {@link ItemFieldRules}, the same as the Edit medicine form, with the same messages.
 *
 * <p>Builder's choices, Prakalya to confirm (marked "⚠" where they decide something):
 * <ul>
 * <li>⚠ Required column: only the name, like the form. A medicine's schedule and Rx flag stay empty until a pharmacist
 * confirms them (catalog rule 2 asks for them before a sale; the import doesn't guess).</li>
 * <li>⚠ Columns are the medicine fields that exist today. Unit and category are not columns because the {@code item}
 * table has no such fields yet (CAT-25); they join the file when the table does.</li>
 * <li>⚠ Duplicate: the same code (ignoring case) when the row has one, otherwise the same name and pack, against the
 * pharmacy's medicines and against earlier rows of the file. No update mode: a duplicate row is an error.</li>
 * <li>⚠ An unknown manufacturer (or a deactivated one, or a schedule not on the list) makes the row an error; nothing
 * is created silently. With "create missing" switched on for the job (CAT-29) an unknown manufacturer is instead listed
 * as "will be created" for review, and approval adds it (audited), as the form does. A deactivated one stays an error.</li>
 * <li>⚠ HSN is checked for shape only (4, 6 or 8 digits); whether it exists in the tax tables waits for the taxation lookup.</li>
 * <li>⚠ Rx required accepts yes / no / true / false / y / n / 1 / 0 in any case.</li>
 * </ul>
 */
@Component
class ItemImportHandler implements ImportHandler {

    static final String TYPE = "items";
    private static final Set<String> YES = Set.of("yes", "y", "true", "1");
    private static final Set<String> NO = Set.of("no", "n", "false", "0");

    private final ItemStore store;
    private final ItemQueries queries;
    private final ItemCreateService creator;
    private final AuditRecorder audit;
    private final Clock clock;
    private final Validator validator;

    ItemImportHandler(ItemStore store, ItemQueries queries, ItemCreateService creator, Validator validator,
            AuditRecorder audit, Clock clock) {
        this.audit = audit;
        this.clock = clock;
        this.store = store;
        this.queries = queries;
        this.creator = creator;
        this.validator = validator;
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public String label() {
        return "Medicines";
    }

    @Override
    public String permission() {
        return ItemEditService.MANAGE;
    }

    @Override
    public List<ImportColumn> columns() {
        return List.of(
                new ImportColumn("name", "Medicine name", true, "The name as printed on the pack. Up to 200 characters.",
                        "Paracetamol 500 mg Tablet"),
                new ImportColumn("code", "Code", false, "Your own item code. Letters, digits, / _ - only; must be new.",
                        "PARA500"),
                new ImportColumn("printName", "Print name", false, "Shown on bills if different from the name.", ""),
                new ImportColumn("brand", "Brand", false, "Brand name. Up to 120 characters.", "Examplecet"),
                new ImportColumn("genericName", "Generic name", false, "Generic name. Up to 300 characters.",
                        "Paracetamol"),
                new ImportColumn("composition", "Composition", false, "Salts and strengths. Up to 500 characters.",
                        "Paracetamol 500 mg"),
                new ImportColumn("manufacturerName", "Manufacturer", false,
                        "Must already be in your manufacturers (the name, any case).", "Example Pharma Ltd"),
                new ImportColumn("dosageForm", "Dosage form", false, "Tablet, Syrup, Injection...", "Tablet"),
                new ImportColumn("packType", "Pack type", false, "Strip, Bottle, Box...", "Strip"),
                new ImportColumn("packQuantity", "Pack quantity", false,
                        "Units in one pack, more than 0, up to 3 decimals.", "10"),
                new ImportColumn("packLabel", "Pack label", false, "As printed, for example 10 tablets.", "10 tablets"),
                new ImportColumn("schedule", "Schedule", false,
                        "A drug schedule code from your list (for example H). Leave empty until a pharmacist confirms.",
                        ""),
                new ImportColumn("rxRequired", "Rx required", false, "Yes or No. Leave empty until confirmed.", ""),
                new ImportColumn("hsnCode", "HSN code", false, "4, 6 or 8 digits.", "3004"));
    }

    @Override
    public List<DuplicateKey> duplicateKeys(ImportRow row) {
        String code = row.text("code");
        if (code != null) {
            return List.of(new DuplicateKey("code", "code:" + code.toLowerCase(Locale.ROOT)));
        }
        String name = row.text("name");
        if (name == null) {
            return List.of();
        }
        return List.of(new DuplicateKey("name", "name:" + ItemStore.normalise(name) + "|"
                + ItemStore.normalise(row.text("packType")) + "|" + ItemStore.normalise(row.text("packQuantity"))
                + "|" + ItemStore.normalise(row.text("packLabel"))));
    }

    @Override
    public List<RowError> validate(ImportRow row) {
        UUID tenantId = TenantContext.requireTenantId();
        List<RowError> errors = new ArrayList<>();
        ItemFieldRules.Fields f = fields(row);

        // The same Bean Validation rules as the form. Fields that fail here are not checked again below.
        List<ConstraintViolation<ItemFieldRules.Fields>> violations = new ArrayList<>(validator.validate(f));
        violations.sort(java.util.Comparator.comparing(v -> v.getPropertyPath().toString()));
        Set<String> bad = new java.util.HashSet<>();
        for (ConstraintViolation<ItemFieldRules.Fields> v : violations) {
            String field = v.getPropertyPath().toString();
            bad.add(field);
            errors.add(new RowError(field, constraintCode(v), v.getMessage()));
        }
        // "must not be blank" is the validator's word; the person sees which column is meant.
        errors.replaceAll(e -> "NOT_BLANK".equals(e.code()) ? new RowError(e.field(), e.code(),
                "Medicine name is required.") : e);

        String schedule = f.schedule() == null ? null : f.schedule().toUpperCase(Locale.ROOT);
        if (schedule != null && !bad.contains("schedule")
                && queries.schedules().stream().noneMatch(s -> s[0].equals(schedule))) {
            errors.add(new RowError("schedule", "CATALOG_SCHEDULE_UNKNOWN", ItemFieldRules.SCHEDULE_UNKNOWN_MESSAGE));
        }
        BigDecimal quantity = null;
        if (f.packQuantity() != null && !bad.contains("packQuantity")) {
            quantity = new BigDecimal(f.packQuantity());
            if (quantity.signum() <= 0) {
                errors.add(new RowError("packQuantity", "CATALOG_PACK_QUANTITY_INVALID",
                        ItemFieldRules.PACK_QUANTITY_INVALID_MESSAGE));
            }
        }
        if (row.text("rxRequired") != null && rx(row.text("rxRequired")) == null) {
            errors.add(new RowError("rxRequired", "CATALOG_RX_REQUIRED_INVALID", "Rx required must be Yes or No."));
        }
        if (f.manufacturerName() != null && !bad.contains("manufacturerName")) {
            ItemStore.ManufacturerRef m = store.manufacturerByName(tenantId, f.manufacturerName()).orElse(null);
            if (m == null && !row.createMissing()) {
                errors.add(new RowError("manufacturerName", "CATALOG_MANUFACTURER_UNKNOWN",
                        "There is no manufacturer named \"" + f.manufacturerName()
                                + "\" in your masters. Add it first, then run the import again."));
            } else if (m != null && !m.active()) {
                errors.add(new RowError("manufacturerName", "CATALOG_MANUFACTURER_INACTIVE",
                        "This manufacturer is inactive. Make it active first, or choose another."));
            }
        }
        if (f.code() != null && !bad.contains("code")) {
            if (store.codeTaken(tenantId, f.code(), new UUID(0, 0))) {
                errors.add(new RowError("code", "CATALOG_ITEM_CODE_TAKEN", ItemFieldRules.CODE_TAKEN_MESSAGE));
            }
        } else if (f.code() == null && f.name() != null && !bad.contains("name") && !bad.contains("packType")
                && !bad.contains("packLabel") && !bad.contains("packQuantity")
                && store.namePackTaken(tenantId, f.name(), f.packType(), quantity, f.packLabel())) {
            errors.add(new RowError("name", "CATALOG_ITEM_DUPLICATE",
                    "A medicine with this name and pack already exists. Give it a code if it is a different one."));
        }
        return errors;
    }

    @Override
    public boolean canCreateMasters() {
        return true;
    }

    @Override
    public List<NewMaster> newMasters(ImportRow row) {
        String name = row.text("manufacturerName");
        if (!row.createMissing() || name == null
                || store.manufacturerByName(TenantContext.requireTenantId(), name).isPresent()) {
            return List.of();
        }
        // The same name however it is spaced is one manufacturer.
        return List.of(new NewMaster("MANUFACTURER", oneSpace(name)));
    }

    @Override
    public UUID create(ImportRow row) {
        UUID tenantId = TenantContext.requireTenantId();
        ItemFieldRules.Fields f = fields(row);
        ItemStore.ManufacturerRef m = null;
        if (f.manufacturerName() != null) {
            m = store.manufacturerByName(tenantId, row.createMissing() ? oneSpace(f.manufacturerName())
                    : f.manufacturerName()).orElse(null);
            if (m == null && row.createMissing()) {
                Instant now = clock.instant();
                ItemStore.Manufacturer added = store.findOrAddManufacturer(tenantId, oneSpace(f.manufacturerName()),
                        TenantContext.userId().orElse(null), now);
                if (added.created()) {
                    audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.MANUFACTURER, added.id(),
                            "Added manufacturer " + added.name() + " from an import")
                            .after(Map.of("name", added.name())));
                }
                m = store.manufacturerByName(tenantId, oneSpace(f.manufacturerName())).orElse(null);
            }
            if (m == null || !m.active()) {
                throw new ImportRowRejected(List.of(new RowError("manufacturerName", "CATALOG_MANUFACTURER_UNKNOWN",
                        "This manufacturer is no longer available.")));
            }
        }
        ItemStore.Values values = new ItemStore.Values(f.code(), f.name(), f.printName(), f.brand(), f.genericName(),
                f.composition(), m == null ? null : m.id(), f.dosageForm(), f.packType(),
                f.packQuantity() == null ? null : new BigDecimal(f.packQuantity()), f.packLabel(),
                f.schedule() == null ? null : f.schedule().toUpperCase(Locale.ROOT), rx(row.text("rxRequired")),
                f.hsnCode(), true, null);
        try {
            return creator.create(values, m == null ? null : m.name());
        } catch (MarunthagamException e) {
            throw new ImportRowRejected(List.of(new RowError("code", e.code(), e.getMessage())));
        }
    }

    private static ItemFieldRules.Fields fields(ImportRow r) {
        return new ItemFieldRules.Fields(r.text("code"), r.text("name"), r.text("printName"), r.text("brand"),
                r.text("genericName"), r.text("composition"), r.text("manufacturerName"), r.text("dosageForm"),
                r.text("packType"), r.text("packQuantity"), r.text("packLabel"), r.text("schedule"),
                r.text("hsnCode"));
    }

    /** True / false for the accepted words, null for an empty or unknown cell. */
    private static Boolean rx(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim().toLowerCase(Locale.ROOT);
        return YES.contains(t) ? Boolean.TRUE : NO.contains(t) ? Boolean.FALSE : null;
    }

    /** {@code NotBlank} becomes {@code NOT_BLANK}, the same code the form's field errors carry. */
    private static String constraintCode(ConstraintViolation<?> v) {
        String simple = v.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName();
        return simple.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toUpperCase(Locale.ROOT);
    }

    private static String oneSpace(String name) {
        return name.trim().replaceAll("\\s+", " ");
    }
}
