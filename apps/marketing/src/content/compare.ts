/*
 * Competitor comparison for /compare. Source: docs/product/research/COMPETITOR_AUDIT.md §6 (second pass, 24-11-2026).
 * `v` has one character per product in `products` order: "1" = the vendor advertises it on a page we read,
 * "0" = not found there (which is NOT proof it does not exist). Vendor claims are unverified.
 * Marunthagam's column is always "planned": the product is in its foundation phase.
 */
export const products = ["Marg", "Vyapar", "eVitalRx", "GoFrugal", "Varthagam"] as const;

export type CompareRow = { a: string; cat: string; v: string; ids: string };

export const compareCats = ["Billing", "Stock", "Finance", "Wholesale", "Platform", "Compliance"] as const;

export const compareRows: CompareRow[] = [
  { a: "Batch, expiry, FEFO, near-expiry", cat: "Stock", v: "11111", ids: "INV-01…05" },
  { a: "Loose / strip sale", cat: "Stock", v: "01010", ids: "CAT-05" },
  { a: "Schedule H / H1 / NDPS registers", cat: "Compliance", v: "11011", ids: "CMP-01" },
  { a: "Estimate, challan, proforma", cat: "Billing", v: "11000", ids: "DOC-01" },
  { a: "Offer engine (combo, time-bound)", cat: "Billing", v: "11111", ids: "PRC-15" },
  { a: "Multi-firm billing at one counter", cat: "Billing", v: "11011", ids: "POS-29" },
  { a: "Customer app and delivery tracking", cat: "Billing", v: "11111", ids: "OMN-02" },
  { a: "Auto bank reconciliation", cat: "Finance", v: "10111", ids: "ACC-07" },
  { a: "GSTR, e-invoice and e-way bill", cat: "Finance", v: "11111", ids: "GST-03…13" },
  { a: "Tally export", cat: "Finance", v: "11100", ids: "ACC-10" },
  { a: "Cash-flow projection", cat: "Finance", v: "01010", ids: "ACX-18" },
  { a: "Sales-rep app and collections", cat: "Wholesale", v: "10011", ids: "MOB-02" },
  { a: "Retailer ordering app / portal", cat: "Wholesale", v: "10011", ids: "WHS-10" },
  { a: "Warehouse picking by scan", cat: "Wholesale", v: "00111", ids: "WHS-19" },
  { a: "Head-office central masters", cat: "Platform", v: "00111", ids: "PLT-29" },
  { a: "Roles, approvals, audit log, MFA", cat: "Platform", v: "11111", ids: "PLT-07" },
  { a: "Custom fields", cat: "Platform", v: "01000", ids: "PLT-30" },
  { a: "Clone company set-up", cat: "Platform", v: "10000", ids: "PLT-31" },
  { a: "Data health check", cat: "Platform", v: "11000", ids: "ADM-14" },
  { a: "Owner app and phone queries", cat: "Platform", v: "10111", ids: "MOB-01" },
];

/** Where Marunthagam aims to be different. Competitor pages we read did not advertise these (not proof they lack them). */
export const differences = [
  { t: "Offline with safe sync", d: "Conflict handling and idempotent replay, not just “works offline”." },
  { t: "One GST engine", d: "The same maths on the server and the offline counter, proven with shared test vectors." },
  { t: "Ledger-based stock", d: "Quantity is never typed over. Every change is a movement, reconciled nightly." },
  { t: "Tenant isolation", d: "Your data is separated by the database itself, with cross-tenant tests on every endpoint." },
  { t: "No hard-coded rates", d: "Tax rates and thresholds are effective-dated settings, so a rate change needs no new release." },
  { t: "Safety and statutory controls", d: "NPPA ceiling check, patient-safety warnings, maker-checker on bank changes, registers built from sales." },
];

export const notAdopted = [
  { t: "Per-medicine doctor commission", d: "Needs legal review before we would build it." },
  { t: "Self-checkout kiosks", d: "Prescription medicines need a pharmacist at the counter." },
];
