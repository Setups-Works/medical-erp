package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.UnitConversions;
import com.setupsworks.marunthagam.modules.imports.api.DuplicateKey;
import com.setupsworks.marunthagam.modules.imports.api.ImportColumn;
import com.setupsworks.marunthagam.modules.imports.api.ImportHandler;
import com.setupsworks.marunthagam.modules.imports.api.ImportRow;
import com.setupsworks.marunthagam.modules.imports.api.ImportRowRejected;
import com.setupsworks.marunthagam.modules.imports.api.RowError;
import com.setupsworks.marunthagam.modules.inventory.repository.OpeningStockQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger.BatchPrices;
import com.setupsworks.marunthagam.modules.inventory.repository.StockLedger;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Component;

/**
 * Opening stock by batch from a file (INV-11, /admin/imports?type=opening_stock). Each row becomes a batch with its
 * balance and one OPENING movement in the stock ledger, in the job's transaction.
 *
 * <p>Builder's choices, Prakalya to confirm: the medicine is found by its Code and must be active; the branch by its
 * Code (left empty it is the only branch, with several it is required); expiry is MM/YYYY or YYYY-MM-DD and means the last
 * day of that month (CALCULATIONS.md section 18); a batch that has already expired is an error (return it to the
 * supplier instead of stocking it); a batch that already exists (same branch, medicine, batch number, expiry and MRP)
 * is an error: an import never adds to existing stock; quantity is above 0 with up to 4 decimals; MRP above 0 with up
 * to 2; the purchase rate is optional. The file counts packs; stock is kept in base units (CALCULATIONS.md), so a
 * medicine with a loose unit needs a conversion from its pack unit, and its cost per base unit is the pack rate
 * divided by the units in a pack.
 */
@Component
class OpeningStockImportHandler implements ImportHandler {

    static final String TYPE = "opening_stock";
    static final String PERMISSION = "inventory.opening.manage";

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern QTY = Pattern.compile("^\\d{1,10}(\\.\\d{1,4})?$");
    private static final Pattern MONEY = Pattern.compile("^\\d{1,10}(\\.\\d{1,2})?$");
    private static final Pattern MONTH_YEAR = Pattern.compile("^(\\d{1,2})[/-](\\d{4})$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    private final OpeningStockQueries store;
    private final StockLedger ledger;
    private final AuditRecorder audit;
    private final Clock clock;
    private final UnitConversions conversions;

    OpeningStockImportHandler(OpeningStockQueries store, StockLedger ledger, AuditRecorder audit, Clock clock, UnitConversions conversions) {
        this.conversions = conversions;
        this.store = store;
        this.ledger = ledger;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public String label() {
        return "Opening stock";
    }

    @Override
    public String permission() {
        return PERMISSION;
    }

    @Override
    public List<ImportColumn> columns() {
        return List.of(
                new ImportColumn("itemCode", "Medicine code", true, "The code of an active medicine.", "MED001"),
                new ImportColumn("branchCode", "Branch code", false,
                        "The branch's code. Empty is fine when you have one branch.", "MAIN"),
                new ImportColumn("batchNo", "Batch number", true, "Up to 40 characters, as printed on the strip.",
                        "B2401"),
                new ImportColumn("expiry", "Expiry", true, "MM/YYYY or YYYY-MM-DD: the last day of that month.",
                        "12/2027"),
                new ImportColumn("mrp", "MRP", true, "Rupees per pack, above 0, up to 2 decimals.", "45.50"),
                new ImportColumn("purchaseRate", "Purchase rate", false,
                        "Rupees per pack you paid. Used for stock value.", "32.00"),
                new ImportColumn("quantity", "Quantity", true, "Packs in stock (a part pack as a decimal), above 0, up to 4 decimals.", "120"));
    }

    @Override
    public List<DuplicateKey> duplicateKeys(ImportRow row) {
        String item = row.text("itemCode");
        String batch = row.text("batchNo");
        LocalDate expiry = expiry(row.text("expiry"));
        String mrp = row.text("mrp");
        if (item == null || batch == null || expiry == null || mrp == null || !MONEY.matcher(mrp).matches()) {
            return List.of();
        }
        String branch = row.text("branchCode") == null ? "" : row.text("branchCode").toUpperCase(Locale.ROOT);
        return List.of(new DuplicateKey("batchNo", "batch:" + branch + ":" + item.toLowerCase(Locale.ROOT) + ":" + batch
                + ":" + expiry + ":" + new BigDecimal(mrp).stripTrailingZeros().toPlainString()));
    }

    @Override
    public List<RowError> validate(ImportRow row) {
        UUID tenantId = TenantContext.requireTenantId();
        List<RowError> errors = new ArrayList<>();
        UUID item = null;
        if (row.text("itemCode") == null) {
            errors.add(new RowError("itemCode", "INVENTORY_OPENING_ITEM_REQUIRED", "Enter the medicine code."));
        } else if ((item = store.itemByCode(tenantId, row.text("itemCode"))) == null) {
            errors.add(new RowError("itemCode", "INVENTORY_OPENING_ITEM_UNKNOWN",
                    "No active medicine has this code. Add the medicine first."));
        }
        UUID branch = branch(row);
        if (branch == null) {
            errors.add(row.text("branchCode") == null
                    ? new RowError("branchCode", "INVENTORY_OPENING_BRANCH_REQUIRED",
                            "Enter the branch code: you have more than one branch.")
                    : new RowError("branchCode", "INVENTORY_OPENING_BRANCH_UNKNOWN", "No branch has this code."));
        }
        String batchNo = row.text("batchNo");
        if (batchNo == null || batchNo.length() > 40 || CONTROL.matcher(batchNo).find()) {
            errors.add(new RowError("batchNo", "INVENTORY_OPENING_BATCH_INVALID",
                    "Enter a batch number of up to 40 characters."));
        }
        LocalDate expiry = expiry(row.text("expiry"));
        if (expiry == null) {
            errors.add(new RowError("expiry", "INVENTORY_OPENING_EXPIRY_INVALID",
                    "Enter the expiry as MM/YYYY or YYYY-MM-DD."));
        } else if (expiry.isBefore(LocalDate.now(clock.withZone(BUSINESS_ZONE)))) {
            errors.add(new RowError("expiry", "INVENTORY_OPENING_EXPIRED",
                    "This batch has already expired. Return it to the supplier instead of stocking it."));
        }
        BigDecimal mrp = money(row.text("mrp"));
        if (mrp == null || mrp.signum() == 0) {
            errors.add(new RowError("mrp", "INVENTORY_OPENING_MRP_INVALID",
                    "Enter the MRP above 0, with up to 2 decimals."));
        }
        if (row.text("purchaseRate") != null && money(row.text("purchaseRate")) == null) {
            errors.add(new RowError("purchaseRate", "INVENTORY_OPENING_RATE_INVALID",
                    "Enter the purchase rate with up to 2 decimals, or leave it empty."));
        }
        String qty = row.text("quantity");
        if (qty == null || !QTY.matcher(qty).matches() || new BigDecimal(qty).signum() == 0) {
            errors.add(new RowError("quantity", "INVENTORY_OPENING_QTY_INVALID",
                    "Enter the quantity above 0, with up to 4 decimals."));
        }
        if (item != null && unitsPerPack(tenantId, item) == null) {
            errors.add(new RowError("itemCode", "INVENTORY_OPENING_UNIT_CONVERSION_MISSING",
                    "Set how many loose units are in a pack of this medicine under Unit conversion."));
        }
        if (errors.isEmpty() && store.batchExists(tenantId, branch, item, batchNo, expiry, mrp)) {
            errors.add(new RowError("batchNo", "INVENTORY_OPENING_BATCH_EXISTS",
                    "This batch is already in stock. An import never adds to existing stock."));
        }
        return errors;
    }

    @Override
    public UUID create(ImportRow row) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID item = store.itemByCode(tenantId, row.text("itemCode"));
        UUID branch = branch(row);
        if (item == null || branch == null) {
            throw new ImportRowRejected(List.of(new RowError("itemCode", "INVENTORY_OPENING_ITEM_UNKNOWN",
                    "The medicine or branch no longer exists.")));
        }
        BigDecimal perPack = unitsPerPack(tenantId, item);
        if (perPack == null) {
            throw new ImportRowRejected(List.of(new RowError("itemCode", "INVENTORY_OPENING_UNIT_CONVERSION_MISSING",
                    "The medicine's unit conversion was removed.")));
        }
        BigDecimal qty = new BigDecimal(row.text("quantity")).multiply(perPack).setScale(4, RoundingMode.HALF_UP);
        BigDecimal rate = money(row.text("purchaseRate"));
        UUID batchId = ledger.opening(tenantId, branch, new BatchPrices(item, row.text("batchNo"), expiry(row.text("expiry")),
                money(row.text("mrp")), null, null, null, rate, rate == null ? null : rate.divide(perPack, 4, RoundingMode.HALF_UP)), qty,
                TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.BATCH, batchId,
                "Opening stock of " + qty.stripTrailingZeros().toPlainString() + " from an import"));
        return batchId;
    }

    /** Base units in one pack: 1 without a loose unit; null when the conversion is missing. */
    private BigDecimal unitsPerPack(UUID tenantId, UUID item) {
        var units = store.units(tenantId, item);
        if (units.packUnitId() == null || units.looseUnitId() == null) {
            return BigDecimal.ONE;
        }
        return conversions.factor(units.packUnitId(), units.looseUnitId()).orElse(null);
    }

    private UUID branch(ImportRow row) {
        UUID tenantId = TenantContext.requireTenantId();
        return row.text("branchCode") == null ? store.onlyBranch(tenantId)
                : store.branchByCode(tenantId, row.text("branchCode"));
    }

    private static BigDecimal money(String text) {
        return text == null || !MONEY.matcher(text).matches() ? null : new BigDecimal(text);
    }

    /** The last day of the month for MM/YYYY, or the date itself for YYYY-MM-DD; null when it is neither. */
    static LocalDate expiry(String text) {
        if (text == null) {
            return null;
        }
        Matcher m = MONTH_YEAR.matcher(text);
        try {
            if (m.matches()) {
                return YearMonth.of(Integer.parseInt(m.group(2)), Integer.parseInt(m.group(1))).atEndOfMonth();
            }
            return LocalDate.parse(text);
        } catch (java.time.DateTimeException e) {
            return null;
        }
    }
}
