/**
 * Mock reference data, copied from the marunthagam-api seed migrations on feature/7-tenancy-onboarding
 * (V202611262000 state, V202611262300 lookup_option / setting_definition / onboarding_step). Mocks only: the app
 * itself always reads these from the API. Keep in sync when the migrations change.
 */
export const STATES = [
  ["01", "Jammu and Kashmir", "UNION_TERRITORY"], ["02", "Himachal Pradesh", "STATE"], ["03", "Punjab", "STATE"],
  ["04", "Chandigarh", "UNION_TERRITORY"], ["05", "Uttarakhand", "STATE"], ["06", "Haryana", "STATE"],
  ["07", "Delhi", "UNION_TERRITORY"], ["08", "Rajasthan", "STATE"], ["09", "Uttar Pradesh", "STATE"],
  ["10", "Bihar", "STATE"], ["11", "Sikkim", "STATE"], ["12", "Arunachal Pradesh", "STATE"], ["13", "Nagaland", "STATE"],
  ["14", "Manipur", "STATE"], ["15", "Mizoram", "STATE"], ["16", "Tripura", "STATE"], ["17", "Meghalaya", "STATE"],
  ["18", "Assam", "STATE"], ["19", "West Bengal", "STATE"], ["20", "Jharkhand", "STATE"], ["21", "Odisha", "STATE"],
  ["22", "Chhattisgarh", "STATE"], ["23", "Madhya Pradesh", "STATE"], ["24", "Gujarat", "STATE"],
  ["26", "Dadra and Nagar Haveli and Daman and Diu", "UNION_TERRITORY"], ["27", "Maharashtra", "STATE"],
  ["29", "Karnataka", "STATE"], ["30", "Goa", "STATE"], ["31", "Lakshadweep", "UNION_TERRITORY"], ["32", "Kerala", "STATE"],
  ["33", "Tamil Nadu", "STATE"], ["34", "Puducherry", "UNION_TERRITORY"], ["35", "Andaman and Nicobar Islands", "UNION_TERRITORY"],
  ["36", "Telangana", "STATE"], ["37", "Andhra Pradesh", "STATE"], ["38", "Ladakh", "UNION_TERRITORY"], ["97", "Other Territory", "OTHER"],
].map(([code, name, kind]) => ({ code: code!, name: name!, kind: kind! }));

const list = (rows: [string, string][]) => rows.map(([code, label]) => ({ code, label }));

export const LISTS = {
  onboarding_data_path: list([["START_FRESH", "Start fresh"], ["TEMPLATES", "Excel or CSV files"], ["MIGRATE", "Move from my current software"]]),
  business_type: list([["RETAIL", "Retail pharmacy"], ["WHOLESALE", "Wholesale / distributor"], ["BOTH", "Both retail and wholesale"], ["HOSPITAL", "Hospital pharmacy"], ["CHAIN", "Chain (2+ shops)"]]),
  branch_count: list([["ONE", "1"], ["TWO_TO_FIVE", "2–5"], ["SIX_PLUS", "6+"]]),
  catalogue_size: list([["UNDER_2000", "Fewer than 2,000 medicines"], ["FROM_2000_TO_10000", "2,000–10,000 medicines"], ["OVER_10000", "More than 10,000 medicines"]]),
  current_software: list([["MARG", "Marg"], ["TALLY", "Tally"], ["BUSY", "Busy"], ["VYAPAR", "Vyapar"], ["GOFRUGAL", "GoFrugal"], ["OTHER", "Other"], ["NONE", "Paper / none"]]),
  language: list([["EN", "English"], ["TA", "தமிழ் (Tamil)"], ["HI", "हिन्दी (Hindi)"]]),
  support_language: list([["EN", "English"]]),
  registration_type: list([["REGULAR", "Regular"], ["COMPOSITION", "Composition"], ["UNREGISTERED", "Not registered"]]),
  stock_valuation_method: list([["BATCH_COST", "Each batch at its own cost"], ["WEIGHTED_AVERAGE", "Weighted average"], ["FIFO", "First in, first out (FIFO)"]]),
  negative_stock_policy: list([["BLOCK", "Block the sale"], ["WARN", "Warn and allow"]]),
  setting_group: list([["STOCK", "Stock"], ["PRICING", "Pricing and rounding"], ["PRINTING", "Printing"]]),
  safety_ack_mode: list([["OFF", "No safety warnings"], ["BILLER", "Show warnings; whoever makes the bill confirms them"], ["PHARMACIST", "Show warnings; only a pharmacist or the owner confirms them"]]),
  paper_size: list([["THERMAL_2IN", "Thermal 2 inch"], ["THERMAL_3IN", "Thermal 3 inch"], ["A5", "A5"], ["A4", "A4"], ["DOT_MATRIX", "Dot-matrix"]]),
  import_gst_registration_type: list([["REGULAR", "Regular"], ["COMPOSITION", "Composition"], ["UNREGISTERED", "Unregistered"], ["SEZ", "SEZ"], ["OVERSEAS", "Overseas"]]),
  drug_schedule: list([["OTC", "OTC (No Rx)"], ["H", "Schedule H"], ["H1", "Schedule H1"], ["X", "Schedule X"], ["G", "Schedule G"], ["NDPS", "NDPS"]]),
  product_department: list([["PHARMA", "Pharma"], ["OTC", "OTC"], ["SURGICAL", "Surgical"], ["FMCG", "FMCG"], ["COSMETICS", "Cosmetics"], ["AYURVEDA", "Ayurveda"], ["VETERINARY", "Veterinary"]]),
  product_nature: list([["FINISHED_GOODS", "Finished goods"], ["CONSUMABLE", "Consumable"], ["SERVICE", "Service"], ["ASSET", "Asset"]]),
  product_unit: list([["STRIP", "Strip"], ["BOX", "Box"], ["BOTTLE", "Bottle"], ["VIAL", "Vial"], ["TUBE", "Tube"], ["SACHET", "Sachet"], ["TABLET", "Tablet"], ["CAPSULE", "Capsule"], ["PCS", "Pieces"]]),
  vendor_type: list([["MANUFACTURER", "Manufacturer"], ["DISTRIBUTOR", "Distributor"], ["STOCKIST", "Stockist"], ["CNF_AGENT", "C&F agent"], ["SUPER_STOCKIST", "Super stockist"], ["OTHER", "Other"]]),
  customer_type: list([["RETAIL", "Retail (person)"], ["RETAILER", "Retailer (pharmacy)"], ["HOSPITAL", "Hospital"], ["CLINIC", "Clinic"], ["INSTITUTION", "Institution"], ["DOCTOR", "Doctor"]]),
  msme_category: list([["NOT_APPLICABLE", "Not applicable"], ["MICRO", "Micro"], ["SMALL", "Small"], ["MEDIUM", "Medium"]]),
  rate_tax_mode: list([["EXCLUSIVE", "Exclusive of GST"], ["INCLUSIVE", "Inclusive of GST"]]),
  opening_side: list([["DR", "Debit (Dr)"], ["CR", "Credit (Cr)"]]),
  yes_no: list([["YES", "Yes"], ["NO", "No"]]),
};

export const GSTIN_REQUIRED: Record<string, boolean> = { REGULAR: true, COMPOSITION: true, UNREGISTERED: false };

export const BUSINESS_TYPE_LICENCES: Record<string, string[]> = {
  RETAIL: ["DRUG_RETAIL"],
  WHOLESALE: ["DRUG_WHOLESALE"],
  BOTH: ["DRUG_RETAIL", "DRUG_WHOLESALE"],
  HOSPITAL: ["DRUG_RETAIL"],
  CHAIN: ["DRUG_RETAIL"],
};

/** Same data the API serves from setting_definition (label, help, group, type, limits, pattern); a TEXT setting's max is its longest length. */
export const SETTINGS: { key: string; type: string; listCode?: string; defaultValue: string; min?: number; max?: number; pattern?: string; label: string; help: string; groupCode: string }[] = [
  { key: "stock.negative_policy", type: "LIST", listCode: "negative_stock_policy", defaultValue: "BLOCK", label: "Negative stock", help: "What happens when a sale needs more than the stock on hand.", groupCode: "STOCK" },
  { key: "stock.fefo_default", type: "BOOLEAN", defaultValue: "true", label: "Sell earliest-expiry batch first", help: "Billing picks the batch that expires first (FEFO) unless the operator chooses another.", groupCode: "STOCK" },
  { key: "returns.no_bill_allowed", type: "BOOLEAN", defaultValue: "false", label: "Take back medicines without the bill", help: "Off: a return needs its bill. On: only sealed, unexpired medicines that need no prescription and no cold storage, sold by the branch in the days below. A manager posts it. GST already paid on the sale can't be claimed back without the bill.", groupCode: "RETURNS" },
  { key: "returns.no_bill_days", type: "INTEGER", defaultValue: "7", min: 1, max: 90, label: "Without the bill: sold in the last (days)", help: "A medicine the branch has not sold in these days is not taken back without its bill.", groupCode: "RETURNS" },
  { key: "stock.near_expiry_days", type: "INTEGER", defaultValue: "90", min: 1, max: 365, label: "Near-expiry warning (days)", help: "Stock expiring within this many days is flagged as near expiry.", groupCode: "STOCK" },
  { key: "stock.expiry_block_days", type: "INTEGER", defaultValue: "0", min: 0, max: 365, label: "Stop selling this many days before expiry", help: "Billing refuses a batch this many days before it expires. 0 blocks only stock that has already expired.", groupCode: "STOCK" },
  { key: "stock.low_stock_alerts", type: "BOOLEAN", defaultValue: "true", label: "Low-stock alerts", help: "Tell me when an item falls to its reorder level.", groupCode: "STOCK" },
  { key: "pricing.round_grand_total", type: "BOOLEAN", defaultValue: "true", label: "Round the invoice total to the nearest rupee", help: "The difference is shown on the invoice as a round-off line.", groupCode: "PRICING" },
  { key: "pricing.mrp_inclusive", type: "BOOLEAN", defaultValue: "true", label: "Bill at MRP, tax included", help: "The selling price already contains GST (MRP-inclusive, as retail pharmacies bill). Turn off to add GST on top.", groupCode: "PRICING" },
  { key: "pricing.loose_sale", type: "BOOLEAN", defaultValue: "true", label: "Allow loose sale", help: "Sell part of a strip or pack (loose tablets, millilitres).", groupCode: "PRICING" },
  { key: "pricing.max_discount_percent", type: "INTEGER", defaultValue: "100", min: 0, max: 100, label: "Highest discount on a bill (%)", help: "No bill discount can go above this. 100 means no cap. A role's own limit can be lower.", groupCode: "PRICING" },
  { key: "pricing.discount_caps_enabled", type: "BOOLEAN", defaultValue: "false", label: "Enforce configured discount caps", help: "When enabled, the lowest configured item, category, party, customer-group, role or business cap applies. Over-cap discounts require approval.", groupCode: "PRICING" },
  { key: "invoice.paper_size", type: "LIST", listCode: "paper_size", defaultValue: "A4", label: "Print format (paper size)", help: "The paper the invoice prints on by default.", groupCode: "PRINTING" },
  { key: "invoice.header_lines", type: "TEXT", defaultValue: "", max: 200, label: "Bill header lines", help: "Printed under the shop name, for example a tagline or phone number.", groupCode: "PRINTING" },
  { key: "invoice.terms", type: "TEXT", defaultValue: "", max: 500, label: "Terms and conditions", help: "Printed at the foot of the bill.", groupCode: "PRINTING" },
  { key: "invoice.bank_details", type: "TEXT", defaultValue: "", max: 300, label: "Bank details", help: "Printed on wholesale invoices so customers know where to pay.", groupCode: "PRINTING" },
  { key: "invoice.upi_id", type: "TEXT", defaultValue: "", max: 100, pattern: "^[a-zA-Z0-9.\\-_]{2,256}@[a-zA-Z]{2,64}$", label: "UPI ID", help: "Shown on the bill as a UPI QR code, for example shop@bank.", groupCode: "PRINTING" },
  { key: "invoice.declaration", type: "TEXT", defaultValue: "", max: 300, label: "Declaration", help: "A line of text printed above the signature.", groupCode: "PRINTING" },
];

/** The API's rule for one value: type, limits, option, and for TEXT the length, no spaces at the ends, no control characters, the pattern. */
export const settingOk = (d: { type: string; listCode?: string; min?: number; max?: number; pattern?: string }, v: string): boolean =>
  d.type === "BOOLEAN" ? v === "true" || v === "false"
  : d.type === "INTEGER" ? /^\d+$/.test(v) && Number(v) >= (d.min ?? 0) && Number(v) <= (d.max ?? Infinity)
  : d.type === "TEXT" ? v.length <= (d.max ?? 1000) && v === v.trim() && !/[\u0000-\u0009\u000B-\u001F\u007F-\u009F]/.test(v) && (v === "" || !d.pattern || new RegExp(d.pattern).test(v))
  : (LISTS[d.listCode as keyof typeof LISTS] ?? []).some((o) => o.code === v);

/** Guided tour (practice_tour_step, V202612303600). `automatic`: ticked by a posted document, not by the screen. */
export const PRACTICE_TOUR = [
  { code: "PURCHASE", sortOrder: 1, title: "Make a purchase", description: "Enter a bill from the practice supplier and post it. The stock goes up.", needsFeature: "purchase", automatic: true },
  { code: "BILL", sortOrder: 2, title: "Bill at the counter with F2, F9, F10", description: "F2 finds a medicine, F9 takes the payment, F10 saves the bill.", needsFeature: "billing", automatic: true },
  { code: "RETURN", sortOrder: 3, title: "Return an item", description: "Take back a medicine from your practice bill and post the return.", needsFeature: "sales return", automatic: true },
  { code: "DAY_BOOK", sortOrder: 4, title: "See the day book", description: "See the purchase, the bill and the return in one day.", needsFeature: "day book", automatic: false },
];

export const STEPS = [
  { code: "BUSINESS", required: true, available: true, phase: "P2", route: "/onboarding/business" },
  { code: "COMPANY", required: true, available: true, phase: "P2", route: "/onboarding/pharmacy" },
  { code: "LICENCES", required: true, available: true, phase: "P2", route: "/onboarding/licences" },
  { code: "BRANCHES", required: true, available: true, phase: "P2", route: "/onboarding/branches" },
  { code: "BOOKS", required: true, available: true, phase: "P2", route: "/onboarding/books" },
  { code: "CONFIGURATION", required: true, available: true, phase: "P2", route: "/onboarding/configuration" },
  { code: "TEAM", required: false, available: true, phase: "P2", route: "/onboarding/team" },
  { code: "DATA", required: false, available: true, phase: "P3", route: "/onboarding/data" },
  { code: "DEVICES", required: false, available: true, phase: "P4", route: "/onboarding/devices" },
  { code: "PLAN", required: false, available: true, phase: "P6", route: "/onboarding/plan" },
  { code: "PRACTICE", required: false, available: true, phase: "P4", route: "/onboarding/practice" },
];

export const FY_START_MONTH = 4;
export const GO_LIVE_MAX_DAYS_AHEAD = 7;
export const MIN_PASSWORD_LENGTH = 10;
export const TERMS_VERSION = "draft-2026-11";
export const START_OPTIONS = ["TRIAL", "DEMO", "LICENSE_KEY"];

/** Fixed codes the mock accepts, shown in the mock-mode hints. */
export const MOCK_OTP = "123456";
export const MOCK_INVITE_TOKEN = "demo-invite";
export const MOCK_RESET_TOKEN = "demo-reset";

/** Invitable roles (marunthagam-api `role` table, V202611271200). */
export const INVITABLE_ROLES = [
  { code: "BRANCH_MANAGER", label: "Branch manager" },
  { code: "PHARMACIST", label: "Pharmacist" },
  { code: "BILLING_OPERATOR", label: "Billing operator" },
  { code: "INVENTORY_MANAGER", label: "Inventory manager" },
  { code: "ACCOUNTANT", label: "Accountant" },
  { code: "SALES_REP", label: "Sales representative" },
];
export const INVITATION_VALID_DAYS = 7;

/** Every role (marunthagam-api `role` table): assignable = invitable; allBranches from role.all_branches (V202611271500). */
export const ALL_ROLES = [
  { code: "OWNER", label: "Business owner", assignable: false, allBranches: true },
  { code: "ADMIN", label: "Administrator", assignable: false, allBranches: false },
  ...INVITABLE_ROLES.map((r) => ({ ...r, assignable: true, allBranches: false })),
  { code: "CASHIER", label: "Cashier", assignable: false, allBranches: false },
];

/** role_permission seed as far as the built pages need it (identity + tenancy migrations). */
export const ROLE_PERMISSIONS: Record<string, string[]> = {
  OWNER: [
    "audit.log.export",
    "audit.log.view",
    "audit.stream.manage",
    "catalog.barcode.print",
    "catalog.bulk.approve",
    "catalog.bulk.update",
    "catalog.bundle.manage",
    "catalog.bundle.view",
    "catalog.rack.manage",
    "catalog.rack.view",
    "catalog.item.discontinue",
    "catalog.item.export",
    "catalog.item.manage",
    "catalog.item.merge",
    "catalog.item.view",
    "catalog.schedule.manage",
    "identity.invitation.manage",
    "identity.invitation.view",
    "identity.role.manage",
    "identity.role.view",
    "identity.user.manage",
    "identity.user.view",
    "imports.job.manage",
    "imports.job.view",
    "inventory.adjustment.approve",
    "inventory.adjustment.create",
    "inventory.adjustment.view",
    "inventory.batch.block",
    "inventory.mrp.revise",
    "inventory.dashboard.view",
    "inventory.location.manage",
    "inventory.lowstock.view",
    "inventory.reconciliation.run",
    "inventory.reconciliation.view",
    "inventory.reorder.manage",
    "inventory.stock.view",
    "inventory.valuation.view",
    "party.customer.create",
    "party.customer.view",
    "party.supplier.create",
    "party.supplier.view",
    "purchase.dashboard.view",
    "purchase.invoice.view",
    "purchase.order.manage",
    "purchase.order.view",
    "purchase.ratecontract.manage",
    "purchase.ratecontract.view",
    "purchase.supplierprice.manage",
    "purchase.supplierprice.view",
    "reporting.purchase.view",
    "taxation.settings.manage",
    "tenancy.numbering.manage",
    "tenancy.onboarding.manage",
    "tenancy.onboarding.view",
    "tenancy.settings.manage",
    "tenancy.settings.view",
  ],
  BRANCH_MANAGER: ["catalog.item.manage", "catalog.item.view", "catalog.rack.view", "identity.user.view", "inventory.adjustment.approve", "inventory.adjustment.create", "inventory.adjustment.view", "inventory.batch.block", "inventory.dashboard.view", "inventory.location.manage", "inventory.lowstock.view", "inventory.reconciliation.view", "inventory.stock.view", "party.customer.view", "party.supplier.view", "purchase.dashboard.view", "purchase.invoice.view", "purchase.order.manage", "purchase.order.view", "reporting.purchase.view", "tenancy.settings.view"],
  INVENTORY_MANAGER: ["Purchases, GRN, batches, expiry, stock audit and transfers.", "catalog.barcode.print", "catalog.bundle.manage", "catalog.bundle.view", "catalog.item.view", "catalog.rack.manage", "catalog.rack.view", "inventory.adjustment.create", "inventory.adjustment.view", "inventory.batch.block", "inventory.mrp.revise", "inventory.dashboard.view", "inventory.lowstock.view", "inventory.reconciliation.run", "inventory.reconciliation.view", "inventory.reorder.manage", "inventory.location.manage", "inventory.stock.view", "inventory.valuation.view", "party.supplier.view", "purchase.dashboard.view", "purchase.invoice.view", "purchase.order.manage", "purchase.order.view", "purchase.ratecontract.manage", "purchase.ratecontract.view", "purchase.supplierprice.manage", "purchase.supplierprice.view"],
};

// Batch categories (IJX-03, V202612141200): OW IM see and manage them.
// API keys (ADM-12, V202612302600): the owner.
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "sales.fleet.view", "sales.fleet.manage"];
// Medicines from a bill (MKT-09): OW IM.
for (const role of ["OWNER", "INVENTORY_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "assistant.items.propose"];
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "developer.key.view", "developer.key.manage", "developer.webhook.view", "developer.webhook.manage"];
for (const role of ["OWNER", "INVENTORY_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "inventory.batchcategory.manage", "inventory.batchcategory.view"];
for (const role of ["OWNER", "ACCOUNTANT"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "audit.datahealth.view", "subscription.billing.view", "subscription.billing.pay", "compliance.retention.view", "compliance.retention.manage", "tenancy.support.use", "sales.delivery.view", "sales.delivery.manage", "sales.delivery.settle", "data.exit.manage", "tenancy.branding.manage", "tenancy.sandbox.manage", "reporting.gst.view", "reporting.gst.export", "reporting.cashflow.view", "reporting.cashflow.export", "reporting.commission.view", "reporting.commission.export", "reporting.retention.view", "reporting.retention.export", "accounting.commission.post", "payment.gateway.manage", "compliance.register.manage", "taxation.return.manage", "accounting.integration.export", "accounting.integration.manage", "compliance.audit.view", "crm.greeting.manage", "crm.refill.manage", "crm.reminder.view", "crm.followup.manage", "crm.campaign.manage", "crm.complaint.view", "crm.complaint.manage", "crm.feedback.view", "crm.feedback.manage", "crm.dose.view", "crm.dose.manage", "crm.ticket.view", "crm.ticket.manage", "assistant.chat.use", "assistant.settings.manage", "assistant.documents.read", "assistant.documents.manage", "security.sso.manage", "sales.gsp.manage", "hospital.ip.view", "hospital.ip.manage", "hospital.claim.manage", "hospital.rx.view", "hospital.rx.manage", "online.order.view", "online.order.manage", "online.channel.manage", "crm.dashboard.view", "crm.membership.view", "crm.membership.manage", "crm.segment.view", "crm.segment.manage", "crm.loyalty.view", "crm.loyalty.manage"];

// Customer and product intelligence (ANX-04, ANX-10): OW BM AC.
for (const role of ["OWNER", "BRANCH_MANAGER", "ACCOUNTANT"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "reporting.intelligence.view", "reporting.intelligence.export"];

// goods received notes (PUR-03): view and manage for the roles that receive stock. Appended here, not in the lists above,
// so this block stays apart from the other purchase permissions.
for (const role of ["OWNER", "BRANCH_MANAGER", "INVENTORY_MANAGER", "ACCOUNTANT"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "inventory.statement.view"];
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "inventory.statement.send"];
for (const role of ["OWNER", "BRANCH_MANAGER", "ACCOUNTANT"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "payment.collection.manage", "payment.collection.view"];
for (const role of ["OWNER", "BRANCH_MANAGER", "INVENTORY_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "purchase.grn.manage", "purchase.grn.view", "purchase.grn-check.manage", "purchase.grn-check.view"];

// sales targets (WHS-22, V202612300200): owner and branch manager.
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "sales.target.manage", "sales.target.view"];
// field sales (MOB-02, V202612301400)
for (const role of ["OWNER", "BRANCH_MANAGER", "SALES_REP"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "fieldsales.visit.manage"];
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "fieldsales.team.view"];
ROLE_PERMISSIONS.OWNER?.push("fieldsales.team.manage");

// field collection (MOB-03, V202612303700)
for (const role of ["OWNER", "ACCOUNTANT", "SALES_REP"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "payment.collection.record"];

// sub-stockists (WHS-18, V202612300400): owner, branch manager and accountant.
for (const role of ["OWNER", "BRANCH_MANAGER", "ACCOUNTANT"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "sales.substockist.manage", "sales.substockist.view"];

// devices (AUT-11, V202612052100): owner and branch manager, as in the migration (ADMIN has no mock role).
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "sync.device.manage", "sync.device.view"];

// tenant health (PLT-40, V202612231210): owner and branch manager (OW BM).
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "tenancy.health.view"];

// practice mode (AUT-12, V202612061100): everyone on the page can look, owner and branch manager can change.
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "tenancy.practice.manage", "tenancy.practice.view"];
// set-up help (AUT-14, V202612171700): the owner only, like the onboarding permissions.
for (const role of ["OWNER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "tenancy.help.manage", "tenancy.help.view"];
// Supplier returns, the history (RET-03, V202612080900): OW BM IM.
for (const role of ["OWNER", "BRANCH_MANAGER", "INVENTORY_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "returns.purchase.view", "returns.purchase.manage"];
// Supplier debit notes (RET-03, V202612081800): OW AC.
for (const role of ["OWNER", "ACCOUNTANT"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "returns.debitnote.view"];
// sales returns history (RET-01, V202612082200): OW BM PH BO.
for (const role of ["OWNER", "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "returns.sales.view", "returns.sales.manage"];
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "returns.sales.nobill"];
// return inspection (RET-08, V202612083200): OW BM IM PH see and save.
for (const role of ["OWNER", "BRANCH_MANAGER", "INVENTORY_MANAGER", "PHARMACIST"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "returns.inspection.view", "returns.inspection.manage"];
// sales credit notes (RET-02, V202612082400): OW BM AC.
for (const role of ["OWNER", "BRANCH_MANAGER", "ACCOUNTANT"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "returns.creditnote.view", "returns.creditnote.print"];
// Supplier ledger (PTY-06, V202612171000): OW AC (AU has no mock role).
for (const role of ["OWNER", "ACCOUNTANT"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "party.ledger.view"];
// Supplier outstanding (PTY-06 + ACC-09, V202612171400): OW AC.
for (const role of ["OWNER", "ACCOUNTANT"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "party.outstanding.view"];
// Customer credit limit (PTY-07, V202612181300): OW AC set the limit and days and grant overrides.
for (const role of ["OWNER", "ACCOUNTANT"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "party.credit.manage", "credit.override.grant"];
// Supplier payments (ACC-02, V202612171500): OW AC see and manage them.
for (const role of ["OWNER", "ACCOUNTANT"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "payment.supplier.view", "payment.supplier.manage", "payment.customer.view", "payment.customer.manage"];
// HSN summary (GST-02, V202612091000): OW AC.
for (const role of ["OWNER", "ACCOUNTANT"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "taxation.report.view"];
// Supplier claims (RET-04, V202612081000): OW BM IM AC see and manage them.
for (const role of ["OWNER", "BRANCH_MANAGER", "INVENTORY_MANAGER", "ACCOUNTANT"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "returns.claim.view", "returns.claim.manage"];
// customer (retailer) claims (WHS-13): OW BM AC.
for (const role of ["OWNER", "BRANCH_MANAGER", "ACCOUNTANT"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "returns.customerclaim.view", "returns.customerclaim.manage"];
// Add supplier / Add customer (PTY-01/02/03, V202612072000): OW BM IM add suppliers, OW BM BO add customers.
for (const role of ["BRANCH_MANAGER", "INVENTORY_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "party.supplier.create"];
for (const role of ["BRANCH_MANAGER", "BILLING_OPERATOR"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "party.customer.create"];
for (const role of ["PHARMACIST", "BILLING_OPERATOR"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "tenancy.practice.view"];

// alert rules (NTF-05, V202612061400): owner and branch manager. The notification centre itself needs no permission.
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "notification.rule.manage", "notification.rule.view"];
// discount report (RPT-15, V202612091800): owner and branch manager.
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "reporting.discount.view"];
// batch-wise sales and traceability (RPT-14, V202612091700): owner, branch manager, inventory manager.
for (const role of ["OWNER", "BRANCH_MANAGER", "INVENTORY_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "reporting.batch.view"];
// item-wise sales report (RPT-02, V202612091600): owner, branch manager, inventory manager.
for (const role of ["OWNER", "BRANCH_MANAGER", "INVENTORY_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "reporting.sales.view"];
// sales registers (RPT-02, ANX-06, ANX-07, V202612231200): owner, branch manager, accountant, auditor.
for (const role of ["OWNER", "BRANCH_MANAGER", "ACCOUNTANT", "AUDITOR"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "reporting.salesregister.view", "reporting.salesregister.export"];
// profit report (RPT-06, ANX-01, V202612231300): owner and accountant.
for (const role of ["OWNER", "ACCOUNTANT"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "reporting.profit.view", "reporting.profit.export"];
// payment behaviour (RPT-19, V202612231700).
for (const role of ["OWNER", "ACCOUNTANT"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "reporting.paybehaviour.view", "reporting.paybehaviour.export"];
// exception report and group register (RPT-18, RPT-22, V202612231600).
for (const role of ["OWNER", "BRANCH_MANAGER", "AUDITOR"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "reporting.exceptions.view", "reporting.exceptions.export"];
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "reporting.groups.view", "reporting.groups.export"];
// grouped outstanding download (RPT-17, V202612231530): the roles that see outstanding balances.
for (const role of Object.keys(ROLE_PERMISSIONS)) if (ROLE_PERMISSIONS[role]?.includes("party.outstanding.view")) ROLE_PERMISSIONS[role] = [...ROLE_PERMISSIONS[role]!, "reporting.outstanding.export"];
// report downloads (RPT-16, V202612131000 and V202612131400): the roles that may view the report.
for (const role of ["OWNER", "BRANCH_MANAGER", "INVENTORY_MANAGER", "ACCOUNTANT"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "reporting.purchase.export"];
for (const role of ["OWNER", "BRANCH_MANAGER", "INVENTORY_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "reporting.sales.export", "reporting.batch.export"];
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "reporting.discount.export"];
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "reporting.branch.view", "reporting.branch.export"];
// email notification settings (NTF-02, V202612092100): owner only.
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "notification.email.manage", "notification.email.view"];
// customer groups and opening balances (PTY-12, PTY-10, V202612101300).
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "party.group.manage", "party.group.view"];
ROLE_PERMISSIONS.AUDITOR = [...(ROLE_PERMISSIONS.AUDITOR ?? []), "reporting.cashflow.view"];
ROLE_PERMISSIONS.ACCOUNTANT = [...(ROLE_PERMISSIONS.ACCOUNTANT ?? []), "party.group.view", "party.opening.manage"];
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "party.opening.manage", "accounting.opening.view", "accounting.opening.manage", "accounting.books.view", "accounting.ledger.manage", "party.interest.manage", "party.rolelink.manage", "accounting.adjustment.view", "accounting.adjustment.manage"];
ROLE_PERMISSIONS.ACCOUNTANT = [...(ROLE_PERMISSIONS.ACCOUNTANT ?? []), "accounting.opening.view", "accounting.opening.manage", "accounting.books.view", "accounting.ledger.manage"];
// party default discounts (PTY-27, V202612161000).
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "party.discount.manage"];
for (const role of ["OWNER", "BRANCH_MANAGER", "INVENTORY_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "party.transport.manage"];
// purchase entry (V202612141200).
for (const role of ["OWNER", "BRANCH_MANAGER", "INVENTORY_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "purchase.invoice.create", "purchase.invoice.post"];
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "purchase.invoice.reverse"];
// reorder management (V202612141000).
for (const role of ["OWNER", "BRANCH_MANAGER", "INVENTORY_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "purchase.reorder.manage", "purchase.reorder.view"];
// onboarding data step: opening stock import (V202612131600).
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "inventory.opening.manage"];
// purchase import mapping (V202612161200).
for (const role of ["OWNER", "INVENTORY_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "purchase.import.manage", "purchase.inbox.manage", "purchase.offer.manage"];
// financial dashboard (DSH-05, V202612111000).
for (const role of ["OWNER", "ACCOUNTANT"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "finance.reports.view", "accounting.incometax.view", "accounting.incometax.manage"];
// wholesale dashboard (DSH-03): owner only, there is no wholesale manager role yet.
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "sales.wholesale.view"];
// license activation (LIC-03, V202612171600): the owner only.
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "subscription.license.activate", "subscription.license.view", "subscription.plan.view", "subscription.plan.manage", "reporting.dashboard.view", "reporting.margin.view"];
// online payments (POS-08, V202612320000): the accountant only looks.
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "payment.online.view", "payment.online.refund"];
ROLE_PERMISSIONS.ACCOUNTANT = [...(ROLE_PERMISSIONS.ACCOUNTANT ?? []), "payment.online.view"];
// business bank accounts (ADM-02, V202612092200): owner adds, accountant looks.
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "payment.bank.manage", "payment.bank.view", "payment.cheque.manage", "payment.cheque.view", "accounting.posting.manage", "accounting.posting.view", "returns.ratenote.manage", "returns.ratenote.view", "tenancy.periodlock.view", "tenancy.periodlock.manage", "tenancy.periodlock.unlock", "accounting.journal.view", "accounting.journal.manage", "accounting.yearclose.view", "accounting.yearclose.manage", "accounting.yearclose.reopen", "accounting.bankclear.manage"];
ROLE_PERMISSIONS.ACCOUNTANT = [...(ROLE_PERMISSIONS.ACCOUNTANT ?? []), "payment.bank.view", "payment.cheque.manage", "payment.cheque.view", "accounting.posting.manage", "accounting.posting.view", "returns.ratenote.manage", "returns.ratenote.view", "tenancy.periodlock.view", "tenancy.periodlock.manage", "accounting.journal.view", "accounting.journal.manage", "accounting.yearclose.view", "accounting.yearclose.manage", "accounting.bankclear.manage"];
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "party.bank.manage", "party.record.merge"];
ROLE_PERMISSIONS.ACCOUNTANT = [...(ROLE_PERMISSIONS.ACCOUNTANT ?? []), "party.bank.manage"];
// bank approval, income-tax / MSME and payment reminders (PTY-20..23, V202612191100).
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "party.bank.approve", "party.tax.manage", "party.reminder.manage"];
ROLE_PERMISSIONS.ACCOUNTANT = [...(ROLE_PERMISSIONS.ACCOUNTANT ?? []), "party.tax.manage", "party.reminder.manage"];
// firms and branch settings (PLT-02 / PLT-03, V202612073000): owner changes both, a branch manager may look at branches.
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "tenancy.branch.manage", "tenancy.branch.view", "tenancy.firm.manage", "tenancy.firm.view", "tenancy.warehouse.manage", "tenancy.warehouse.view", "tenancy.warehousesetting.manage"];
ROLE_PERMISSIONS.BRANCH_MANAGER = [...(ROLE_PERMISSIONS.BRANCH_MANAGER ?? []), "tenancy.branch.view"];
// company profile (/admin/company, V202612121900): owner only.
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "tenancy.company.manage", "tenancy.company.view"];
// activity timeline (DSH-07, V202612061500): owner and branch manager.
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "audit.activity.view"];
// retail dashboard (DSH-02, V202612061300): OW BM PH BO.
for (const role of ["OWNER", "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "sales.dashboard.view"];
for (const role of ["OWNER", "PHARMACIST"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "compliance.patient.read", "compliance.patient.manage"];

// sales invoice list (POS-20, V202612082000): OW BM PH BO AC (no auditor role yet).
for (const role of ["OWNER", "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR", "ACCOUNTANT"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "sales.invoice.view"];
// Sales orders (WHS-01): the owner and the branch manager, like the migration.
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "sales.order.manage", "sales.order.view", "sales.challan.manage", "sales.challan.view", "sales.dispatch-check.manage", "sales.dispatch-check.view"];
// bill reprint (POS-10 / POS-25 / POS-27, V202612191500): OW BM PH BO print and reprint.
for (const role of ["OWNER", "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "sales.invoice.print"];
for (const role of ["OWNER", "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "sales.invoice.create", "sales.invoice.post"];
// suspended bills (POS-09, V202612083000): OW BM PH BO hold, see and discard them.
for (const role of ["OWNER", "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "sales.held.manage", "sales.held.view"];

// counter billing (/sales/pos, V202612191300): OW BM PH BO bill; all but BO may pass over the earliest expiry.
for (const role of ["OWNER", "BRANCH_MANAGER", "PHARMACIST", "BILLING_OPERATOR"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "sales.bill.create"];
for (const role of ["OWNER", "BRANCH_MANAGER", "PHARMACIST"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "sales.bill.fefo-override"];
// the rest of the counter (V202612281000): a pharmacist confirms swaps and safety warnings, a manager sees margins and keeps the services.
for (const role of ["OWNER", "PHARMACIST"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "sales.bill.convert", "sales.safety.acknowledge"];
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "sales.bill.margin", "sales.service.manage"];

// document masters (DOC-04, V202612074000): the owner manages; branch manager and accountant can look.
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "sales.master.manage", "sales.master.view"];
for (const role of ["BRANCH_MANAGER", "ACCOUNTANT", "INVENTORY_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "sales.master.view"];

// free-quantity schemes (PRC-04, V202612041600): the owner only, as in the migration.
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "pricing.scheme.manage", "pricing.scheme.view"];
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "pricing.pricelist.manage", "pricing.pricelist.view"];

/** permission + permission_module seeds (V202611262101 … V202611301200). */
export const PERMISSION_MODULES = [
  { code: "tenancy", label: "Business set-up", permissions: [["tenancy.health.view", "See the health of the business: device sync, failed jobs, queues, licence and backups"], ["tenancy.branch.manage", "Add and change branches, their address, contact and licences"], ["tenancy.branch.view", "See the branches and their settings"], ["tenancy.company.manage", "Change the company profile (business name, address, contact)"], ["tenancy.company.view", "See the company profile (business details)"], ["tenancy.firm.manage", "Add, change and switch off firms"], ["tenancy.firm.view", "See the firms (companies) of the business"], ["tenancy.help.manage", "Request a set-up call and give or stop support access"], ["tenancy.help.view", "See set-up help: call request, support access and what support did"], ["tenancy.numbering.manage", "Set up document number series"], ["tenancy.onboarding.view", "See the onboarding checklist and steps"], ["tenancy.onboarding.manage", "Fill in onboarding steps and go live"], ["tenancy.practice.manage", "Start and end practice mode and mark tour steps done"], ["tenancy.practice.view", "See practice mode and the guided tour"], ["tenancy.settings.manage", "Change the business settings (stock, pricing, printing)"], ["tenancy.settings.view", "See the business settings (stock, pricing, printing)"]] },
  {
    code: "identity",
    label: "Users and roles",
    permissions: [
      ["identity.invitation.manage", "Invite staff, resend and revoke invitations"],
      ["identity.invitation.view", "See staff invitations and the roles and branches they can carry"],
      ["identity.role.manage", "Create, rename and archive roles and change their permissions"],
      ["identity.role.view", "See roles and the permissions each one carries"],
      ["identity.user.manage", "Change a person's roles and branches, deactivate and reactivate accounts"],
      ["identity.user.view", "See staff accounts, their roles and branches"],
    ],
  },
  { code: "notification", label: "Notifications", permissions: [["notification.email.manage", "Switch email notifications on or off and choose what is emailed"], ["notification.email.view", "See the email notification settings"], ["notification.rule.manage", "Switch alert rules on or off and set their thresholds"], ["notification.rule.view", "See the alert rules"]] },
  { code: "subscription", label: "Plan and license", permissions: [["subscription.license.activate", "Activate the license key the business bought"], ["subscription.license.view", "See the business's license: plan, dates and limits"], ["subscription.plan.view", "See the plan, its limits and the plans on offer"], ["subscription.plan.manage", "Choose the business's plan (start a trial)"]] },
  { code: "payment", label: "Payments", permissions: [["payment.customer.manage", "Record receipts from customers, mark cheques cleared and reverse a receipt"], ["payment.customer.view", "See money received from customers"], ["payment.collection.record", "Collect money from your own customers: record a receipt and share it (no clearing or reversing)"], ["payment.bank.manage", "Add, rename and switch off the business's bank accounts"], ["payment.bank.view", "See the business's bank accounts (last four digits only)"]] },
  { code: "payment", label: "Payments", permissions: [["payment.bank.manage", "Add, rename and switch off the business's bank accounts"], ["payment.bank.view", "See the business's bank accounts (last four digits only)"], ["payment.collection.manage", "Tag bills to a collector, note collections and close collection sheets"], ["payment.collection.view", "See collection sheets and the assigned-vs-collected report"], ["payment.supplier.manage", "Record payments to suppliers, mark cheques cleared and reverse a payment"], ["payment.supplier.view", "See payments made to suppliers"]] },
  { code: "finance", label: "Accounts and finance", permissions: [["finance.reports.view", "See the financial dashboard"], ["accounting.incometax.view", "See the income-tax overview"], ["accounting.incometax.manage", "Change the tax estimate and record advance tax paid"]] },
  { code: "trade", label: "Online ordering", permissions: [["trade.connection.manage", "Invite retailers, join distributors and end online ordering links"]] },
  { code: "sales", label: "Sales", permissions: [["sales.voucher.view", "See gift vouchers and what is left on them"], ["sales.voucher.manage", "Sell, extend, refund and close gift vouchers, and see their codes"], ["sales.dashboard.view", "See the retail dashboard"], ["sales.wholesale.view", "See the wholesale dashboard"], ["sales.invoice.view", "See sales invoices"], ["sales.invoice.print", "Print and reprint sales invoices"], ["sales.order.manage", "Create, confirm and cancel sales orders"], ["sales.order.view", "See sales orders and their lines"], ["sales.challan.manage", "Pack, dispatch, deliver and cancel delivery challans"], ["sales.challan.view", "See delivery challans and the dispatch register"], ["sales.dispatch-check.manage", "Scan, remove scans and complete a dispatch check"], ["sales.dispatch-check.view", "See dispatch checks and their mismatches"], ["sales.held.manage", "Hold bills and discard held bills"], ["sales.held.view", "See suspended (held) bills"], ["sales.master.manage", "Add and change salesmen, transporters, terms, narrations and payment modes"], ["sales.master.view", "See salesmen, transporters, terms, narrations and payment modes"]] },
  { code: "purchase", label: "Purchases", permissions: [["purchase.import.manage", "Map a supplier's bill file to our fields and medicines"], ["purchase.inbox.manage", "See supplier bills received by email and turn them into draft purchases"], ["purchase.offer.manage", "Load and match the price lists of distributors who are not on Marunthagam"], ["purchase.invoice.create", "Enter purchase invoices"], ["purchase.ratecontract.manage", "Add, change and remove distributor rate contracts"], ["purchase.ratecontract.view", "See distributor rate contracts"], ["purchase.invoice.post", "Post a purchase invoice into stock"], ["purchase.invoice.reverse", "Reverse a posted purchase invoice"], ["purchase.dashboard.view", "See the purchase dashboard"], ["purchase.grn.manage", "Record and cancel goods received notes"], ["purchase.grn.view", "See goods received notes and their lines"], ["purchase.invoice.view", "See the list of purchase invoices"], ["purchase.order.manage", "Create, issue and cancel purchase orders"], ["purchase.order.view", "See purchase orders and their lines"], ["purchase.supplierprice.manage", "Set and remove the agreed rate of a medicine for a supplier"], ["purchase.supplierprice.view", "See the agreed and last rates of a supplier"]] },
  { code: "purchase", label: "Purchases", permissions: [["purchase.indent.view", "See indents and how far each outlet's request has got"], ["purchase.indent.manage", "Raise, change, submit and cancel an outlet's indent"], ["purchase.indent.consolidate", "Head office: put indent lines on a purchase order, send them from a warehouse or decline them"], ["purchase.reorder.manage", "Add to the short book, close entries and order from suggestions"], ["purchase.reorder.view", "See reorder suggestions and the short book"], ["purchase.dashboard.view", "See the purchase dashboard"], ["purchase.grn.manage", "Record and cancel goods received notes"], ["purchase.grn.view", "See goods received notes and their lines"], ["purchase.invoice.view", "See the list of purchase invoices"], ["purchase.order.manage", "Create, issue and cancel purchase orders"], ["purchase.order.view", "See purchase orders and their lines"], ["purchase.supplierprice.manage", "Set and remove the agreed rate of a medicine for a supplier"], ["purchase.supplierprice.view", "See the agreed and last rates of a supplier"]] },
  { code: "reporting", label: "Reports", permissions: [["reporting.dashboard.view", "Open the home dashboard as the landing page"], ["reporting.margin.view", "See gross margin on the dashboard"], ["reporting.branch.export", "Download the branch comparison"], ["reporting.branch.view", "Compare branches: sales, margin, stock and expiry"], ["reporting.batch.export", "Download the batch-wise sales report and recall lists as a file"], ["reporting.batch.view", "See batch-wise sales and who received a batch"], ["reporting.discount.export", "Download the discount report as a file"], ["reporting.discount.view", "See the discount report"], ["reporting.purchase.export", "Download the purchase reports as a file"], ["reporting.purchase.view", "See purchase history and the purchase register"], ["reporting.salesregister.export", "Download the sales registers as a file"], ["reporting.salesregister.view", "See the sales, POS and sales-return registers and trends"], ["reporting.exceptions.export", "Download the exception report as a file"], ["reporting.exceptions.view", "See the exception (bill audit) report"], ["reporting.groups.export", "Download the group register as a file"], ["reporting.groups.view", "See the group register"], ["reporting.paybehaviour.export", "Download the payment behaviour report as a file"], ["reporting.paybehaviour.view", "See how promptly customers pay"], ["reporting.profit.export", "Download the profit report as a file"], ["reporting.profit.view", "See the profit report: margin on cost and rate differences"], ["reporting.outstanding.export", "Download the grouped outstanding report as a file"], ["reporting.sales.export", "Download the sales reports as a file"], ["reporting.sales.view", "See sales reports (item-wise sales)"]] },
  { code: "taxation", label: "GST settings", permissions: [["taxation.report.view", "See GST reports"], ["taxation.settings.manage", "Set up GST rates and HSN rates"]] },
  { code: "inventory", label: "Inventory", permissions: [["pricing.rule.view", "See margin price rules and company-wise discounts"], ["pricing.rule.manage", "Add and change margin price rules and company-wise discounts"], ["sales.invoice.dispatch", "Add or correct the dispatch details of a posted invoice"], ["sales.invoice.einvoice", "Make the e-invoice of a posted invoice"], ["sales.shift.view", "See counter shifts and the day-end report"], ["sales.shift.manage", "Open and close a counter shift"], ["sales.order.fulfil", "See the pick list of a confirmed order and raise an invoice from it"], ["sales.quotation.view", "See quotations"], ["sales.quotation.manage", "Make, cancel and convert quotations"], ["inventory.reservation.view", "See reserved stock and what is available"], ["inventory.reservation.manage", "Reserve stock by hand and release a manual reservation"], ["inventory.aging.view", "See stock aging by inward date and by expiry"], ["inventory.fastmoving.view", "See the ABC ranking of medicines and the stock flow"], ["inventory.nonmoving.view", "See the dead and slow-moving stock report"], ["inventory.count.view", "See stock counts and their differences"], ["inventory.count.manage", "Start a stock count, enter counted quantities and cancel a count"], ["inventory.count.post", "Post a stock count: write its differences into the stock ledger"], ["inventory.reallocation.view", "See suggestions to move non-moving or short-expiry stock"], ["inventory.journal.view", "See stock journals"], ["inventory.journal.manage", "Post and reverse stock journals"], ["inventory.voucher.view", "See stock inward and outward vouchers"], ["inventory.voucher.manage", "Post and reverse stock inward and outward vouchers"], ["inventory.transfer.view", "See stock transfers between branches"], ["inventory.transfer.manage", "Send stock to another branch, receive a transfer or cancel one in transit"], ["inventory.adjustment.approve", "Approve or reject stock adjustments made by someone else"], ["inventory.adjustment.create", "Record a stock adjustment and cancel your own"], ["inventory.adjustment.view", "See stock adjustments"], ["inventory.mrp.revise", "Change the MRP of batches in every branch, from a date"], ["inventory.batch.block", "Block, recall and release batches"], ["inventory.batchcategory.manage", "Add, change and deactivate batch categories"], ["inventory.batchcategory.view", "See batch categories such as cold chain and high value"], ["inventory.dashboard.view", "See the inventory dashboard"], ["inventory.location.manage", "Move stock between the warehouses of a branch"], ["inventory.lowstock.view", "See medicines at or below their reorder level"], ["inventory.reconciliation.run", "Run the stock ledger check now"], ["inventory.reconciliation.view", "See stock ledger drift and past reconciliation runs"], ["inventory.reorder.manage", "Set and remove reorder levels"], ["inventory.stock.view", "See stock on hand, batches, valuation and movement history"], ["inventory.valuation.view", "See stock value as on a date"]] },
  { code: "inventory", label: "Inventory", permissions: [["inventory.statement.send", "Email the stock and sales statement to the company"], ["inventory.statement.view", "See the stock and sales statement per company and download it"], ["inventory.opening.manage", "Import opening stock by batch"], ["inventory.adjustment.approve", "Approve or reject stock adjustments made by someone else"], ["inventory.adjustment.create", "Record a stock adjustment and cancel your own"], ["inventory.adjustment.view", "See stock adjustments"], ["inventory.batch.block", "Block, recall and release batches"], ["inventory.dashboard.view", "See the inventory dashboard"], ["inventory.location.manage", "Move stock between the warehouses of a branch"], ["inventory.lowstock.view", "See medicines at or below their reorder level"], ["inventory.reconciliation.run", "Run the stock ledger check now"], ["inventory.reconciliation.view", "See stock ledger drift and past reconciliation runs"], ["inventory.reorder.manage", "Set and remove reorder levels"], ["inventory.stock.view", "See stock on hand, batches, valuation and movement history"], ["inventory.valuation.view", "See stock value as on a date"]] },
  { code: "returns", label: "Returns", permissions: [["returns.claim.manage", "Raise supplier claims and record what the supplier answers"], ["returns.inspection.manage", "Record the condition of a returned item"], ["returns.inspection.view", "See returned items waiting for inspection"], ["returns.purchase.manage", "Write and cancel draft purchase returns"], ["returns.claim.view", "See claims raised on suppliers"], ["returns.customerclaim.manage", "Record customer claims and how they were resolved"], ["returns.customerclaim.view", "See claims made by customers and retailers"], ["returns.creditnote.view", "See credit notes given to customers"], ["returns.creditnote.print", "Print and reprint credit notes given to customers"], ["returns.debitnote.view", "See debit notes raised on suppliers"], ["returns.purchase.view", "See purchase returns to suppliers"], ["returns.sales.manage", "Write and cancel draft sales returns"], ["returns.sales.nobill", "Approve and post a sales return without the bill"], ["returns.sales.view", "See sales returns from customers"]] },
  { code: "party", label: "Customers and suppliers", permissions: [["approval.discount.request", "Ask a manager to allow a counter bill's discount above your limit"], ["approval.request.view", "See approval requests and the approval rules"], ["approval.request.decide", "Approve or reject requests raised by someone else"], ["approval.rule.manage", "Switch an approval on or off and set the value above which it is needed"], ["party.registration.view", "See party registration links and the details parties submitted"], ["party.registration.manage", "Send, revoke, approve or reject party registration links"], ["party.statement.send", "Send a customer's or supplier's account statement by email or WhatsApp"], ["party.discount.manage", "Set a supplier's or customer's default discounts"], ["party.transport.manage", "Set a supplier's or customer's default transporter, transport mode and vehicle type"], ["party.bank.manage", "Add or change a supplier's bank account"], ["party.bank.approve", "Approve or reject a change to a supplier's bank account that someone else asked for"], ["party.tax.manage", "Set the income-tax and MSME details of a supplier or customer"], ["party.reminder.manage", "Set when payment reminders go out for a supplier or customer"], ["party.group.manage", "Add and change customer groups and put customers in them"], ["party.credit.manage", "Set a customer's credit limit and credit days"], ["credit.override.grant", "Let one bill go above a customer's credit limit, and take that permission back"], ["party.group.view", "See customer groups"], ["party.opening.manage", "Set a supplier's or customer's opening balance"], ["accounting.opening.view", "See the opening balance check (Dr = Cr)"], ["accounting.opening.manage", "Import the opening balances of ledger accounts"], ["party.interest.manage", "Set the interest on overdue of a supplier or customer"], ["party.rolelink.manage", "Link a supplier and a customer that are the same business"], ["accounting.adjustment.view", "See contra vouchers and interest notes"], ["accounting.adjustment.manage", "Issue and reverse contra vouchers and interest notes"], ["accounting.books.view", "See the chart of accounts, the general ledger and the trial balance"], ["accounting.ledger.manage", "Add a ledger of your own to the chart of accounts"], ["party.record.merge", "Merge duplicate suppliers, customers or retailers into one"], ["party.customer.create", "Create customers"], ["party.customer.view", "See the customer and retailer list and details"], ["party.supplier.create", "Create suppliers"], ["party.supplier.view", "See the supplier list and details"], ["party.ledger.view", "See a supplier's ledger: bills, debit notes, balance and ageing"], ["party.outstanding.view", "See what is still owed: a supplier's open bills or a customer's open invoices, and their age"]] },
  { code: "imports", label: "Data import", permissions: [["imports.job.manage", "Upload, approve, run again and discard imports"], ["imports.job.view", "See imports, their rows and errors"]] },
  { code: "pricing", label: "Pricing & schemes", permissions: [["pricing.offer.manage", "Add, change and switch off offers and coupon codes"], ["pricing.offer.view", "See offers, coupon codes and what they gave"], ["pricing.pricelist.manage", "Add and change price lists and their rates"], ["pricing.pricelist.view", "See price lists"], ["pricing.scheme.manage", "Add, change and switch off free-quantity schemes"], ["pricing.scheme.view", "See free-quantity schemes"]] },
  { code: "sync", label: "Devices and sync", permissions: [["sync.device.manage", "Register, rename and retire devices"], ["sync.device.view", "See the registered devices"]] },
  { code: "audit", label: "Audit", permissions: [["audit.activity.view", "See the activity timeline"], ["audit.datahealth.view", "Run the data health checks"], ["audit.log.export", "Download the audit log as CSV or JSON"], ["audit.log.view", "See the audit report: who changed what, and when"], ["audit.stream.manage", "Set up and stop streaming the audit log to a security tool"]] },
  {
    code: "catalog",
    label: "Medicines",
    permissions: [
      ["catalog.barcode.print", "Print barcode labels for loose and repacked medicines"],
      ["catalog.bulk.approve", "Approve or reject bulk updates started by someone else"],
      ["catalog.bulk.update", "Preview and start bulk updates of medicines"],
      ["catalog.bundle.manage", "Add, change and deactivate bundles / kits"],
      ["catalog.bundle.view", "See bundles / kits made of component medicines"],
      ["catalog.item.discontinue", "Mark a medicine discontinued and put it back in use"],
      ["catalog.item.export", "Download the medicine list as a file"],
      ["catalog.item.manage", "Change medicine details"],
      ["catalog.item.merge", "Merge duplicate medicines into one"],
      ["catalog.item.view", "See the medicine list and medicine details"],
      ["catalog.rack.manage", "Add, change and deactivate rack locations"],
      ["catalog.rack.view", "See rack, shelf and bin locations"],
      ["catalog.schedule.manage", "See and record the rules of each drug schedule"],
    ],
  },
] as const;

export const ROLE_DESCRIPTIONS: Record<string, string> = {
  OWNER: "Runs the business. Has every permission and sees every branch.",
  BRANCH_MANAGER: "Runs their branches: sales, stock, approvals and staff.",
  PHARMACIST: "Prescriptions, medicine search, billing and registers.",
  BILLING_OPERATOR: "Counter billing, invoices, customers and returns within limits.",
  ACCOUNTANT: "Ledgers, receipts, payments, expenses, GST and financial reports.",
};
// Doctor master (PTY-05, PTY-32, V202612081200): OW BM PH see and change it.
for (const role of ["OWNER", "BRANCH_MANAGER", "PHARMACIST"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "compliance.doctor.view", "compliance.doctor.manage"];
// Pharmacist master (CMP-04, V202612171200): OW BM see it, only OW changes it.
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "compliance.pharmacist.view"];
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "compliance.pharmacist.manage"];
// Prescription register (CMP-03, V202612091400): view / capture / read for OW BM PH; files for OW PH.
for (const role of ["OWNER", "BRANCH_MANAGER", "PHARMACIST"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "compliance.prescription.view", "compliance.prescription.manage", "compliance.prescription.read"];
for (const role of ["OWNER", "PHARMACIST"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "compliance.prescription.attach"];
// Schedule H / H1 register (CMP-01, V202612171000): OW PH (the AUDITOR role is not in the mock roles).
for (const role of ["OWNER", "PHARMACIST"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "compliance.register.view"];
// Prescription-linked billing (POS-06, V202612161200): link a captured prescription to a posted sale, OW PH BM BO (builder's choice, Prakalya to confirm).
for (const role of ["OWNER", "PHARMACIST", "BRANCH_MANAGER", "BILLING_OPERATOR"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "compliance.prescription.link"];
for (const role of ["OWNER", "PHARMACIST", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "compliance.prescription.unlink"];
// NPPA ceiling prices and the MRP check (CMP-12, V202612091200): OW PH only (no auditor role yet).
for (const role of ["OWNER", "PHARMACIST"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "compliance.ceiling.view", "compliance.ceiling.manage"];
// Banned and recalled drugs (CAT-12, V202612091100): OW PH see and change it (no auditor role yet).
for (const role of ["OWNER", "PHARMACIST"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "compliance.banned.view", "compliance.banned.manage"];
// Restricted medicine alerts (CMP-09, V202612171100): OW BM PH see them (read only).
for (const role of ["OWNER", "BRANCH_MANAGER", "PHARMACIST"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "compliance.alerts.view"];

ROLE_PERMISSIONS.BRANCH_MANAGER = [...(ROLE_PERMISSIONS.BRANCH_MANAGER ?? []), "reporting.dashboard.view"];

for (const role of ["OWNER", "ACCOUNTANT"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "party.statement.send"];

ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "purchase.indent.view", "purchase.indent.manage", "purchase.indent.consolidate", "inventory.transfer.view", "inventory.transfer.manage"];

ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "party.registration.view", "party.registration.manage"];

ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "approval.request.view", "approval.request.decide", "approval.rule.manage", "approval.discount.request", "approval.credit.request"];

ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "inventory.voucher.view", "inventory.voucher.manage"];
ROLE_PERMISSIONS.OWNER = [...ROLE_PERMISSIONS.OWNER, "inventory.journal.view", "inventory.journal.manage"];

ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "inventory.reallocation.view"];

ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "inventory.count.view", "inventory.count.manage", "inventory.count.post"];
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "inventory.nonmoving.view"];
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "inventory.fastmoving.view"];
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "inventory.aging.view"];
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "inventory.reservation.view", "inventory.reservation.manage"];
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "sales.quotation.view", "sales.quotation.manage"];
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "sales.order.fulfil"];
for (const role of ["OWNER", "BRANCH_MANAGER"]) ROLE_PERMISSIONS[role] = [...(ROLE_PERMISSIONS[role] ?? []), "trade.connection.manage", "pricing.offer.view", "pricing.offer.manage", "sales.voucher.view", "sales.voucher.manage"];
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "sales.shift.view", "sales.shift.manage"];
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "sales.invoice.dispatch", "sales.invoice.einvoice"];
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "pricing.rule.view", "pricing.rule.manage"];
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "sales.eway.view", "sales.eway.manage"];
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "returns.replacement.view", "returns.replacement.manage"];
ROLE_PERMISSIONS.OWNER = [...(ROLE_PERMISSIONS.OWNER ?? []), "compliance.destruction.view", "compliance.destruction.manage", "compliance.licence.view", "crm.stockrequest.view", "crm.stockrequest.manage", "notification.sms.view", "notification.sms.manage", "reporting.manufacturer.view", "reporting.manufacturer.export", "reporting.staff.view", "reporting.staff.export", "reporting.salesman.view", "reporting.salesman.export", "reporting.export.view", "reporting.export.run", "reporting.export.schedule", "reporting.export.manage", "reporting.export.restricted", "reporting.export.full", "reporting.export.alert", "identity.accountant.view", "identity.accountant.manage", "sales.printdesign.view", "sales.printdesign.manage", "notification.whatsapp.view", "notification.whatsapp.manage", "reporting.digest.view", "reporting.digest.manage", "security.centre.view", "security.centre.manage", "security.passkey.manage", "reporting.fraud.view", "reporting.fraud.manage", "security.policy.view", "security.policy.manage", "security.keys.manage", "security.data.unmask", "data.exit.view", "data.exit.manage", "central.control.view", "central.control.manage", "central.override.set", "customfield.field.view", "customfield.field.manage", "customfield.value.edit", "tenancy.clone.view", "tenancy.clone.manage"];
