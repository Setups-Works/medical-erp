import type { ImportColumnView, ImportTemplateView } from "@marunthagam/api-client";
import { LISTS, STATES } from "./seed";

const STATE_OPTIONS = STATES.map((s) => ({ code: s.code, label: `${s.code} - ${s.name}` }));

function opts(listCode: keyof typeof LISTS | "__STATE__") {
  if (listCode === "__STATE__") return STATE_OPTIONS;
  return LISTS[listCode].map((o) => ({ code: o.code, label: o.label }));
}

function col(
  key: string,
  label: string,
  required: boolean,
  type: string,
  hint: string,
  tooltip: string,
  defaultValue?: string,
  listCode?: keyof typeof LISTS | "__STATE__",
): ImportColumnView {
  return {
    key,
    label,
    required,
    type,
    hint,
    tooltip,
    defaultValue,
    listCode,
    options: listCode ? opts(listCode) : [],
  };
}

export const MOCK_IMPORT_TEMPLATES: ImportTemplateView[] = [
  {
    code: "ITEMS",
    name: "Medicine & product master",
    description: "Medicines, OTC, surgical and FMCG items with schedules, HSN, MRP, units and rack location.",
    phase: "P3",
    sheetName: "Medicines",
    fileName: "meno-items-template.xlsx",
    columns: [
      col("productName", "Product Name", true, "TEXT", "e.g. Dolo 650 Tablet", "Required. Unique medicine or product name (1-200 chars)."),
      col("printName", "Print Name", false, "TEXT", "e.g. Dolo 650 Tab", "Optional shorter name for thermal bills; defaults to Product Name."),
      col("productCode", "Product Code", false, "TEXT", "e.g. MED-0001", "Optional unique SKU/code; auto-generated from series if left blank."),
      col("department", "Department", true, "DROPDOWN", "Pick from dropdown", "Pick department from dropdown (PHARMA, OTC, SURGICAL, etc.).", "PHARMA", "product_department"),
      col("nature", "Nature of Product", true, "DROPDOWN", "Pick from dropdown", "Pick FINISHED_GOODS, CONSUMABLE, SERVICE, or ASSET.", "FINISHED_GOODS", "product_nature"),
      col("manufacturer", "Manufacturer", false, "TEXT", "e.g. Micro Labs Ltd", "Required when Department is PHARMA. Manufacturer company name."),
      col("saltComposition", "Salt & Strength", false, "TEXT", "e.g. Paracetamol 650 mg", "Required for PHARMA items to match same-composition substitutes."),
      col("unit", "Base Unit", true, "DROPDOWN", "Pick from dropdown", "Selling pack unit from dropdown (STRIP, BOX, BOTTLE, etc.).", "STRIP", "product_unit"),
      col("packSize", "Pack Size", true, "INTEGER", "e.g. 10", "Whole number >= 1 showing units per pack (e.g. 10 tablets per strip).", "10"),
      col("schedule", "Drug Schedule", true, "DROPDOWN", "Pick from dropdown", "Schedule from dropdown: OTC, H, H1, X, G, or NDPS.", "OTC", "drug_schedule"),
      col("hsnCode", "HSN Code", true, "HSN", "e.g. 30049099", "Required 4, 6, or 8 digit HSN code (digits only)."),
      col("defaultMrp", "Default MRP", true, "DECIMAL", "e.g. 34.50", "Default Maximum Retail Price (> 0, up to 2 decimals)."),
      col("salesPrice", "Sales Price", false, "DECIMAL", "e.g. 31.00", "Default selling rate (>= 0, must be <= Default MRP)."),
      col("purchaseRate", "Purchase Rate (PTR)", false, "DECIMAL", "e.g. 24.50", "Default purchase rate (>= 0, must be <= Default MRP)."),
      col("batchEnabled", "Batch Tracked", true, "DROPDOWN", "Pick YES or NO", "Required YES for PHARMA items; pick YES or NO from dropdown.", "YES", "yes_no"),
      col("expiryTracked", "Expiry Tracked", true, "DROPDOWN", "Pick YES or NO", "Required YES for PHARMA items; pick YES or NO from dropdown.", "YES", "yes_no"),
      col("rackLocation", "Rack Location", false, "TEXT", "e.g. RACK-A2", "Shelf or rack code so counter staff find items fast."),
      col("active", "Active", true, "DROPDOWN", "Pick YES or NO", "Active status (YES or NO). Defaults to YES.", "YES", "yes_no"),
    ],
  },
  {
    code: "SUPPLIERS",
    name: "Supplier (vendor) master",
    description: "Distributors, stockists and manufacturers with GSTIN, PAN, drug licences, MSME and credit defaults.",
    phase: "P3",
    sheetName: "Suppliers",
    fileName: "meno-suppliers-template.xlsx",
    columns: [
      col("vendorName", "Vendor Name", true, "TEXT", "e.g. Sri Lakshmi Pharma", "Required unique supplier name (1-200 chars)."),
      col("vendorType", "Vendor Type", true, "DROPDOWN", "Pick from dropdown", "Pick MANUFACTURER, DISTRIBUTOR, STOCKIST, CNF_AGENT, etc.", "DISTRIBUTOR", "vendor_type"),
      col("gstRegistrationType", "GST Type", true, "DROPDOWN", "Pick from dropdown", "REGULAR, COMPOSITION, UNREGISTERED, SEZ, or OVERSEAS.", "REGULAR", "import_gst_registration_type"),
      col("gstin", "GSTIN", false, "GSTIN", "e.g. 33AAJCN0778N1ZZ", "15-char GSTIN (required for Regular/Composition). Must match State."),
      col("pan", "PAN", false, "PAN", "e.g. AAJCN0778N", "10-char PAN (must match GSTIN characters 3-12 when GSTIN is given)."),
      col("contactPerson", "Primary Contact", true, "TEXT", "e.g. Ramesh Kumar", "Required primary contact person name."),
      col("mobile", "Mobile (10 digits)", true, "PHONE", "e.g. 9876543210", "10-digit Indian mobile starting with 6, 7, 8, or 9."),
      col("addressLine1", "Address Line 1", true, "TEXT", "e.g. 14 Anna Salai", "Required billing street address (1-200 chars)."),
      col("city", "City", true, "TEXT", "e.g. Chennai", "Required billing city."),
      col("pin", "PIN Code", true, "PIN", "e.g. 600001", "6-digit Indian PIN code (cannot start with 0)."),
      col("stateCode", "State Code", true, "DROPDOWN", "Pick from dropdown", "2-digit GST state code from dropdown; must match GSTIN prefix.", undefined, "__STATE__"),
      col("msmeCategory", "MSME Category", true, "DROPDOWN", "Pick from dropdown", "NOT_APPLICABLE, MICRO, SMALL, or MEDIUM.", "NOT_APPLICABLE", "msme_category"),
      col("creditDays", "Credit Days", false, "INTEGER", "e.g. 30", "Default supplier credit period in days (0-365).", "30"),
      col("openingBalance", "Opening Balance", false, "DECIMAL", "e.g. 15000.00", "Opening payable/advance >= 0 (max 2 decimals).", "0.00"),
      col("openingSide", "Opening Dr/Cr", false, "DROPDOWN", "Pick DR or CR", "DR or CR (defaults to CR for suppliers).", "CR", "opening_side"),
    ],
  },
  {
    code: "CUSTOMERS",
    name: "Customer & retailer master",
    description: "Retail customers, wholesale pharmacies, hospitals and clinics with GSTIN, licences and credit limits.",
    phase: "P3",
    sheetName: "Customers",
    fileName: "meno-customers-template.xlsx",
    columns: [
      col("customerName", "Customer Name", true, "TEXT", "e.g. Arogya Medical Store", "Required unique customer or pharmacy name (1-200 chars)."),
      col("customerType", "Customer Type", true, "DROPDOWN", "Pick from dropdown", "RETAIL, RETAILER, HOSPITAL, CLINIC, INSTITUTION, or DOCTOR.", "RETAILER", "customer_type"),
      col("gstRegistrationType", "GST Type", true, "DROPDOWN", "Pick from dropdown", "REGULAR, COMPOSITION, UNREGISTERED, SEZ, or OVERSEAS.", "UNREGISTERED", "import_gst_registration_type"),
      col("gstin", "GSTIN", false, "GSTIN", "e.g. 33AAJCN0778N1ZZ", "15-char GSTIN (required for Regular/Composition). Must match State."),
      col("mobile", "Mobile (10 digits)", true, "PHONE", "e.g. 9876543210", "10-digit Indian mobile starting with 6, 7, 8, or 9."),
      col("addressLine1", "Address Line 1", true, "TEXT", "e.g. 22 Gandhi Road", "Required billing address (1-200 chars)."),
      col("city", "City", true, "TEXT", "e.g. Madurai", "Required billing city."),
      col("pin", "PIN Code", true, "PIN", "e.g. 625001", "6-digit Indian PIN code (cannot start with 0)."),
      col("stateCode", "State Code", true, "DROPDOWN", "Pick from dropdown", "2-digit GST state code from dropdown; must match GSTIN prefix.", undefined, "__STATE__"),
      col("drugLicenceNo", "Drug Licence No.", false, "TEXT", "e.g. TN/20/54321", "Required for RETAILER customers (3-40 chars)."),
      col("creditLimit", "Credit Limit", false, "DECIMAL", "e.g. 50000.00", "Maximum credit limit >= 0 (max 2 decimals).", "0.00"),
      col("creditDays", "Credit Days", false, "INTEGER", "e.g. 15", "Credit term in days (0-365).", "15"),
    ],
  },
  {
    code: "OPENING_STOCK",
    name: "Opening stock by batch",
    description: "Batch-wise opening quantities, expiry dates, MRP, purchase cost and rack locations.",
    phase: "P3",
    sheetName: "OpeningStock",
    fileName: "meno-opening-stock-template.xlsx",
    columns: [
      col("itemCodeOrName", "Product Code or Name", true, "TEXT", "e.g. Dolo 650 Tablet", "Required exact product code or product name from Medicine Master."),
      col("batchNo", "Batch No.", true, "TEXT", "e.g. DL2604A", "Required batch number (1-30 chars)."),
      col("mfgDate", "Mfg Date (YYYY-MM-DD)", false, "DATE", "e.g. 2026-04-01", "Optional manufacturing date (YYYY-MM-DD)."),
      col("expiryDate", "Expiry Date (YYYY-MM-DD)", true, "DATE", "e.g. 2028-03-31", "Required expiry date (YYYY-MM-DD); must be after Mfg Date."),
      col("qty", "Opening Qty", true, "DECIMAL", "e.g. 25", "Opening pack quantity (> 0)."),
      col("freeQty", "Free Qty", false, "DECIMAL", "e.g. 0", "Bonus/free stock quantity (>= 0).", "0"),
      col("mrp", "MRP", true, "DECIMAL", "e.g. 34.50", "Batch MRP (> 0, max 2 decimals)."),
      col("purchaseRate", "Purchase Rate", true, "DECIMAL", "e.g. 24.50", "Cost/purchase rate per pack (>= 0, must be <= MRP)."),
      col("salesRate", "Sales Rate", false, "DECIMAL", "e.g. 31.00", "Optional selling rate per pack (>= 0, must be <= MRP)."),
      col("rackLocation", "Rack Location", false, "TEXT", "e.g. RACK-A2", "Optional shelf/rack location for this batch."),
    ],
  },
];

/** Minimal PK header bytes so mocked .xlsx downloads carry a valid ZIP/OOXML signature. */
export function mockXlsxBytes(label: string): Uint8Array {
  return new TextEncoder().encode(`PK\u0003\u0004MOCK-XLSX:${label}`);
}
