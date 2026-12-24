package com.setupsworks.marunthagam.modules.tenancy.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Specification of Marunthagam's Excel import templates (PLT-32, MASTER_FIELDS.md, VALIDATION_AND_BUSINESS_RULES.md §4).
 * Dropdown values are never listed here — every dropdown references a {@code lookup_option} list or {@code state}
 * from the database (ADR-0014).
 */
public final class ImportTemplateCatalog {

    public static final String STATE_LIST_CODE = "__STATE__";
    public static final int MAX_TOOLTIP_LENGTH = 255;

    public enum FieldType {
        TEXT,
        DROPDOWN,
        DECIMAL,
        INTEGER,
        DATE,
        GSTIN,
        PAN,
        PIN,
        PHONE,
        EMAIL,
        HSN,
        FSSAI,
        UDYAM,
        IFSC
    }

    public record ColumnSpec(
            String key,
            String label,
            boolean required,
            FieldType type,
            String hint,
            String tooltip,
            String defaultValue,
            String listCode,
            Integer minLength,
            Integer maxLength,
            BigDecimal minNumber,
            BigDecimal maxNumber) {

        public ColumnSpec {
            if (tooltip != null && tooltip.length() > MAX_TOOLTIP_LENGTH) {
                throw new IllegalStateException("Tooltip for " + key + " exceeds " + MAX_TOOLTIP_LENGTH + " chars");
            }
        }

        public String headerText() {
            return required ? label + " *" : label;
        }
    }

    public record TemplateSpec(
            String code,
            String name,
            String description,
            String phase,
            String sheetName,
            List<ColumnSpec> columns) {
    }

    private static ColumnSpec text(String key, String label, boolean required, int maxLen, String hint,
            String tooltip, String defaultValue) {
        return new ColumnSpec(key, label, required, FieldType.TEXT, hint, tooltip, defaultValue, null,
                required ? 1 : 0, maxLen, null, null);
    }

    private static ColumnSpec dropdown(String key, String label, boolean required, String listCode, String hint,
            String tooltip, String defaultValue) {
        return new ColumnSpec(key, label, required, FieldType.DROPDOWN, hint, tooltip, defaultValue, listCode,
                null, 50, null, null);
    }

    private static ColumnSpec integer(String key, String label, boolean required, int min, int max, String hint,
            String tooltip, String defaultValue) {
        return new ColumnSpec(key, label, required, FieldType.INTEGER, hint, tooltip, defaultValue, null,
                null, null, BigDecimal.valueOf(min), BigDecimal.valueOf(max));
    }

    private static ColumnSpec decimal(String key, String label, boolean required, double min, double max, String hint,
            String tooltip, String defaultValue) {
        return new ColumnSpec(key, label, required, FieldType.DECIMAL, hint, tooltip, defaultValue, null,
                null, null, BigDecimal.valueOf(min), BigDecimal.valueOf(max));
    }

    private static ColumnSpec typed(String key, String label, boolean required, FieldType type, int maxLen,
            String hint, String tooltip) {
        return new ColumnSpec(key, label, required, type, hint, tooltip, null, null, null, maxLen, null, null);
    }

    private static final List<TemplateSpec> TEMPLATES = List.of(
            new TemplateSpec(
                    "ITEMS",
                    "Medicine & product master",
                    "Medicines, OTC, surgical and FMCG items with schedules, HSN, MRP, units and rack location.",
                    "P3",
                    "Medicines",
                    List.of(
                            text("productName", "Product Name", true, 200, "e.g. Dolo 650 Tablet",
                                    "Required. Unique medicine or product name (1-200 chars).", null),
                            text("printName", "Print Name", false, 100, "e.g. Dolo 650 Tab",
                                    "Optional shorter name for thermal bills; defaults to Product Name.", null),
                            text("productCode", "Product Code", false, 40, "e.g. MED-0001",
                                    "Optional unique SKU/code; auto-generated from series if left blank.", null),
                            dropdown("department", "Department", true, "product_department", "Pick from dropdown",
                                    "Pick department from dropdown (PHARMA, OTC, SURGICAL, etc.).", "PHARMA"),
                            dropdown("nature", "Nature of Product", true, "product_nature", "Pick from dropdown",
                                    "Pick FINISHED_GOODS, CONSUMABLE, SERVICE, or ASSET.", "FINISHED_GOODS"),
                            text("manufacturer", "Manufacturer", false, 150, "e.g. Micro Labs Ltd",
                                    "Required when Department is PHARMA. Manufacturer company name.", null),
                            text("brand", "Brand", false, 100, "e.g. Dolo",
                                    "Optional brand or marketing division.", null),
                            text("category", "Category", false, 100, "e.g. Analgesic",
                                    "Product category used in reports and discount rules.", null),
                            text("saltComposition", "Salt & Strength", false, 250, "e.g. Paracetamol 650 mg",
                                    "Required for PHARMA items to match same-composition substitutes.", null),
                            dropdown("unit", "Base Unit", true, "product_unit", "Pick from dropdown",
                                    "Selling pack unit from dropdown (STRIP, BOX, BOTTLE, etc.).", "STRIP"),
                            integer("packSize", "Pack Size", true, 1, 10000, "e.g. 10",
                                    "Whole number >= 1 showing units per pack (e.g. 10 tablets per strip).", "10"),
                            dropdown("schedule", "Drug Schedule", true, "drug_schedule", "Pick from dropdown",
                                    "Schedule from dropdown: OTC, H, H1, X, G, or NDPS.", "OTC"),
                            typed("hsnCode", "HSN Code", true, FieldType.HSN, 8, "e.g. 30049099",
                                    "Required 4, 6, or 8 digit HSN code (digits only)."),
                            decimal("defaultMrp", "Default MRP", true, 0.01, 9999999.99, "e.g. 34.50",
                                    "Default Maximum Retail Price (> 0, up to 2 decimals).", null),
                            decimal("salesPrice", "Sales Price", false, 0.0, 9999999.99, "e.g. 31.00",
                                    "Default selling rate (>= 0, must be <= Default MRP).", null),
                            decimal("purchaseRate", "Purchase Rate (PTR)", false, 0.0, 9999999.99, "e.g. 24.50",
                                    "Default purchase rate (>= 0, must be <= Default MRP).", null),
                            decimal("maxDiscountPct", "Max Discount %", false, 0.0, 100.0, "e.g. 10",
                                    "Maximum item discount percentage (0 to 100).", "0"),
                            dropdown("batchEnabled", "Batch Tracked", true, "yes_no", "Pick YES or NO",
                                    "Required YES for PHARMA items; pick YES or NO from dropdown.", "YES"),
                            dropdown("expiryTracked", "Expiry Tracked", true, "yes_no", "Pick YES or NO",
                                    "Required YES for PHARMA items; pick YES or NO from dropdown.", "YES"),
                            text("rackLocation", "Rack Location", false, 40, "e.g. RACK-A2",
                                    "Shelf or rack code so counter staff find items fast.", null),
                            text("barcode", "Barcode", false, 64, "e.g. 8901234567890",
                                    "Optional unique EAN/UPC barcode.", null),
                            dropdown("active", "Active", true, "yes_no", "Pick YES or NO",
                                    "Active status (YES or NO). Defaults to YES.", "YES"))),
            new TemplateSpec(
                    "SUPPLIERS",
                    "Supplier (vendor) master",
                    "Distributors, stockists and manufacturers with GSTIN, PAN, drug licences, MSME and credit defaults.",
                    "P3",
                    "Suppliers",
                    List.of(
                            text("vendorName", "Vendor Name", true, 200, "e.g. Sri Lakshmi Pharma",
                                    "Required unique supplier name (1-200 chars).", null),
                            text("printName", "Print Name", false, 200, "e.g. Sri Lakshmi Pharma",
                                    "Name printed on purchase orders; defaults to Vendor Name.", null),
                            text("vendorCode", "Vendor Code", false, 40, "e.g. SUP-001",
                                    "Optional unique vendor code; auto-generated if blank.", null),
                            dropdown("vendorType", "Vendor Type", true, "vendor_type", "Pick from dropdown",
                                    "Pick MANUFACTURER, DISTRIBUTOR, STOCKIST, CNF_AGENT, etc.", "DISTRIBUTOR"),
                            dropdown("gstRegistrationType", "GST Type", true, "import_gst_registration_type",
                                    "Pick from dropdown",
                                    "REGULAR, COMPOSITION, UNREGISTERED, SEZ, or OVERSEAS.", "REGULAR"),
                            typed("gstin", "GSTIN", false, FieldType.GSTIN, 15, "e.g. 33AAJCN0778N1ZZ",
                                    "15-char GSTIN (required for Regular/Composition). Must match State."),
                            typed("pan", "PAN", false, FieldType.PAN, 10, "e.g. AAJCN0778N",
                                    "10-char PAN (must match GSTIN characters 3-12 when GSTIN is given)."),
                            text("contactPerson", "Primary Contact", true, 100, "e.g. Ramesh Kumar",
                                    "Required primary contact person name.", null),
                            typed("mobile", "Mobile (10 digits)", true, FieldType.PHONE, 13, "e.g. 9876543210",
                                    "10-digit Indian mobile starting with 6, 7, 8, or 9."),
                            typed("email", "Email", false, FieldType.EMAIL, 254, "e.g. orders@supplier.test",
                                    "Optional valid email address (max 254 chars)."),
                            text("addressLine1", "Address Line 1", true, 200, "e.g. 14 Anna Salai",
                                    "Required billing street address (1-200 chars).", null),
                            text("city", "City", true, 100, "e.g. Chennai",
                                    "Required billing city.", null),
                            typed("pin", "PIN Code", true, FieldType.PIN, 6, "e.g. 600001",
                                    "6-digit Indian PIN code (cannot start with 0)."),
                            dropdown("stateCode", "State Code", true, STATE_LIST_CODE, "Pick from dropdown",
                                    "2-digit GST state code from dropdown; must match GSTIN prefix.", null),
                            text("drugLicenceNo", "Drug Licence No.", false, 40, "e.g. TN/20B/12345",
                                    "Drug licence number (3-40 chars, e.g. 20B/21B).", null),
                            typed("drugLicenceExpiry", "DL Expiry (YYYY-MM-DD)", false, FieldType.DATE, 10,
                                    "e.g. 2028-03-31",
                                    "Required when Drug Licence No. is filled (YYYY-MM-DD)."),
                            typed("fssaiNo", "FSSAI No.", false, FieldType.FSSAI, 14, "e.g. 12423001000123",
                                    "Optional 14-digit FSSAI licence number."),
                            dropdown("msmeCategory", "MSME Category", true, "msme_category", "Pick from dropdown",
                                    "NOT_APPLICABLE, MICRO, SMALL, or MEDIUM.", "NOT_APPLICABLE"),
                            typed("udyamNo", "Udyam No.", false, FieldType.UDYAM, 19, "e.g. UDYAM-TN-02-0001234",
                                    "Required for Micro/Small/Medium: UDYAM-XX-00-0000000."),
                            dropdown("rateMode", "Bill Rate Mode", true, "rate_tax_mode", "Pick from dropdown",
                                    "EXCLUSIVE (rate + tax) or INCLUSIVE of GST.", "EXCLUSIVE"),
                            integer("creditDays", "Credit Days", false, 0, 365, "e.g. 30",
                                    "Default supplier credit period in days (0-365).", "30"),
                            typed("ifsc", "IFSC", false, FieldType.IFSC, 11, "e.g. SBIN0001234",
                                    "Optional 11-char bank IFSC (4 letters + 0 + 6 alphanumeric)."),
                            decimal("openingBalance", "Opening Balance", false, 0.0, 999999999.99, "e.g. 15000.00",
                                    "Opening payable/advance >= 0 (max 2 decimals).", "0.00"),
                            dropdown("openingSide", "Opening Dr/Cr", false, "opening_side", "Pick DR or CR",
                                    "DR or CR (defaults to CR for suppliers).", "CR"))),
            new TemplateSpec(
                    "CUSTOMERS",
                    "Customer & retailer master",
                    "Retail customers, wholesale pharmacies, hospitals and clinics with GSTIN, licences and credit limits.",
                    "P3",
                    "Customers",
                    List.of(
                            text("customerName", "Customer Name", true, 200, "e.g. Arogya Medical Store",
                                    "Required unique customer or pharmacy name (1-200 chars).", null),
                            dropdown("customerType", "Customer Type", true, "customer_type", "Pick from dropdown",
                                    "RETAIL, RETAILER, HOSPITAL, CLINIC, INSTITUTION, or DOCTOR.", "RETAILER"),
                            dropdown("gstRegistrationType", "GST Type", true, "import_gst_registration_type",
                                    "Pick from dropdown",
                                    "REGULAR, COMPOSITION, UNREGISTERED, SEZ, or OVERSEAS.", "UNREGISTERED"),
                            typed("gstin", "GSTIN", false, FieldType.GSTIN, 15, "e.g. 33AAJCN0778N1ZZ",
                                    "15-char GSTIN (required for Regular/Composition). Must match State."),
                            typed("pan", "PAN", false, FieldType.PAN, 10, "e.g. AAJCN0778N",
                                    "10-char PAN (must match GSTIN chars 3-12 if GSTIN is given)."),
                            typed("mobile", "Mobile (10 digits)", true, FieldType.PHONE, 13, "e.g. 9876543210",
                                    "10-digit Indian mobile starting with 6, 7, 8, or 9."),
                            typed("email", "Email", false, FieldType.EMAIL, 254, "e.g. buyer@pharmacy.test",
                                    "Optional valid email address (max 254 chars)."),
                            text("addressLine1", "Address Line 1", true, 200, "e.g. 22 Gandhi Road",
                                    "Required billing address (1-200 chars).", null),
                            text("city", "City", true, 100, "e.g. Madurai",
                                    "Required billing city.", null),
                            typed("pin", "PIN Code", true, FieldType.PIN, 6, "e.g. 625001",
                                    "6-digit Indian PIN code (cannot start with 0)."),
                            dropdown("stateCode", "State Code", true, STATE_LIST_CODE, "Pick from dropdown",
                                    "2-digit GST state code from dropdown; must match GSTIN prefix.", null),
                            text("drugLicenceNo", "Drug Licence No.", false, 40, "e.g. TN/20/54321",
                                    "Required for RETAILER customers (3-40 chars).", null),
                            typed("drugLicenceExpiry", "DL Expiry (YYYY-MM-DD)", false, FieldType.DATE, 10,
                                    "e.g. 2028-06-30",
                                    "Required when Drug Licence No. is filled (YYYY-MM-DD)."),
                            decimal("creditLimit", "Credit Limit", false, 0.0, 999999999.99, "e.g. 50000.00",
                                    "Maximum credit limit >= 0 (max 2 decimals).", "0.00"),
                            integer("creditDays", "Credit Days", false, 0, 365, "e.g. 15",
                                    "Credit term in days (0-365).", "15"),
                            decimal("openingBalance", "Opening Balance", false, 0.0, 999999999.99, "e.g. 4500.00",
                                    "Opening receivable/advance >= 0 (max 2 decimals).", "0.00"),
                            dropdown("openingSide", "Opening Dr/Cr", false, "opening_side", "Pick DR or CR",
                                    "DR or CR (defaults to DR for customers).", "DR"))),
            new TemplateSpec(
                    "OPENING_STOCK",
                    "Opening stock by batch",
                    "Batch-wise opening quantities, expiry dates, MRP, purchase cost and rack locations.",
                    "P3",
                    "OpeningStock",
                    List.of(
                            text("itemCodeOrName", "Product Code or Name", true, 200, "e.g. Dolo 650 Tablet",
                                    "Required exact product code or product name from Medicine Master.", null),
                            text("batchNo", "Batch No.", true, 30, "e.g. DL2604A",
                                    "Required batch number (1-30 chars).", null),
                            typed("mfgDate", "Mfg Date (YYYY-MM-DD)", false, FieldType.DATE, 10, "e.g. 2026-04-01",
                                    "Optional manufacturing date (YYYY-MM-DD)."),
                            typed("expiryDate", "Expiry Date (YYYY-MM-DD)", true, FieldType.DATE, 10, "e.g. 2028-03-31",
                                    "Required expiry date (YYYY-MM-DD); must be after Mfg Date."),
                            decimal("qty", "Opening Qty", true, 0.01, 9999999.0, "e.g. 25",
                                    "Opening pack quantity (> 0).", null),
                            decimal("freeQty", "Free Qty", false, 0.0, 9999999.0, "e.g. 0",
                                    "Bonus/free stock quantity (>= 0).", "0"),
                            decimal("mrp", "MRP", true, 0.01, 9999999.99, "e.g. 34.50",
                                    "Batch MRP (> 0, max 2 decimals).", null),
                            decimal("purchaseRate", "Purchase Rate", true, 0.0, 9999999.99, "e.g. 24.50",
                                    "Cost/purchase rate per pack (>= 0, must be <= MRP).", null),
                            decimal("salesRate", "Sales Rate", false, 0.0, 9999999.99, "e.g. 31.00",
                                    "Optional selling rate per pack (>= 0, must be <= MRP).", null),
                            text("rackLocation", "Rack Location", false, 40, "e.g. RACK-A2",
                                    "Optional shelf/rack location for this batch.", null))));

    private ImportTemplateCatalog() {
    }

    public static List<TemplateSpec> all() {
        return TEMPLATES;
    }

    public static Optional<TemplateSpec> find(String code) {
        if (code == null) {
            return Optional.empty();
        }
        String normalized = code.trim().toUpperCase();
        return TEMPLATES.stream().filter(t -> t.code().equals(normalized)).findFirst();
    }
}
