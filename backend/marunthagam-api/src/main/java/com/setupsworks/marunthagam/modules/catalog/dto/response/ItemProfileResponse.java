package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** A medicine's product profile (CAT-25, CAT-02, CAT-14, CAT-04). */
@Schema(name = "ItemProfile")
public record ItemProfileResponse(UUID itemId, String department, String departmentLabel, String nature,
        String natureLabel, NamedResponse category, NamedResponse therapeuticClass, NamedResponse storageCondition,
        UnitRefResponse packUnit, UnitRefResponse looseUnit, Integer shelfLifeMonths, Integer warrantyMonths,
        boolean barcodeEnabled, boolean batchEnabled, String remarks, String hsnCode, Gst gst, int maxBarcodes,
        List<BarcodeResponse> barcodes, Defaults defaults) {

    /**
     * The GST in force today. {@code source} is HSN, ITEM or NONE; {@code rate} / {@code cess} are percentages with two
     * decimals (null for NONE); {@code taxRateId} is the rate row that applies.
     */
    @Schema(name = "Gst")
    public record Gst(String source, UUID taxRateId, String rate, String cess, boolean taxInclusive) {
    }

    /** Price and stock defaults as decimal text; a null is not set. Suppliers are in rank order. */
    @Schema(name = "ItemDefaultsView")
    public record Defaults(String purchaseDiscountPct, String saleDiscountPct, String maxDiscountPct,
            String minMarkupPct, String maxMarkupPct, String commissionPct, Integer leadTimeDays,
            List<Supplier> preferredSuppliers, NamedResponse defaultInWarehouse,
            NamedResponse defaultOutWarehouse) {
    }

    @Schema(name = "PreferredSupplier")
    public record Supplier(UUID id, String name) {
    }
}
