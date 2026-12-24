/*
 * Feature modules for /features, summarised from docs/product/FEATURES.md. Items planned for later phases are in
 * `later` and shown with a "Later" tag, so the page never promises something the pilot build doesn't have.
 */
export type Module = {
  id: string;
  tag: string;
  title: string;
  body: string;
  points: string[];
  later?: string[];
  color: string;
};

export const modules: Module[] = [
  {
    id: "billing",
    tag: "COUNTER BILLING",
    title: "Bill a prescription without reaching for the mouse",
    body: "A billing screen built for queues: F-keys, barcode-first, and the right batch every time.",
    color: "var(--blue)",
    points: [
      "Keyboard-first billing (F2 item, F3 customer, F9 payment, F10 save & print)",
      "Search by brand, salt, manufacturer or barcode",
      "Earliest-expiry batch picked first; expired stock can't be billed",
      "Cash, UPI, card and credit in one bill, with change calculated",
      "Prescription details required for Schedule H, H1 and X items",
      "Thermal (2\"/3\") and A4/A5 printing; share bills on WhatsApp or SMS",
      "Sales returns against the original bill, with a credit note",
    ],
  },
  {
    id: "inventory",
    tag: "INVENTORY",
    title: "Batch-wise stock that matches the shelf",
    body: "Stock changes only through a movement ledger, so every strip has a history.",
    color: "var(--cyan)",
    points: [
      "Batch, expiry, MRP and purchase rate tracked per batch",
      "Movement ledger for every purchase, sale, return, transfer and adjustment",
      "Near-expiry view at 30, 60 and 90 days with return, discount or transfer actions",
      "Branch-to-branch transfers: dispatch, in transit, receive",
      "Stock counts and approved adjustments",
      "Minimum, maximum and reorder levels per branch",
    ],
    later: ["Reorder suggestions from sales velocity and lead time"],
  },
  {
    id: "purchase",
    tag: "PURCHASE",
    title: "Purchase entry in minutes, not an afternoon",
    body: "Import the distributor's file once and Marunthagam remembers how their codes map to your items.",
    color: "var(--green)",
    points: [
      "Fast keyboard purchase entry with schemes and free quantity",
      "Distributor CSV / Excel import with item-mapping memory",
      "Purchase orders by email or WhatsApp",
      "Purchase and expiry returns to the supplier",
    ],
    later: ["Read lines from a distributor PDF or photo into a draft purchase"],
  },
  {
    id: "wholesale",
    tag: "WHOLESALE",
    title: "Sell to retailers on credit, safely",
    body: "Orders, price lists, schemes and credit limits checked on every invoice.",
    color: "var(--pink)",
    points: [
      "Sales orders from phone or WhatsApp, with price list and scheme applied",
      "Credit limits and overdue checks before an order is accepted",
      "Outstanding, ageing and collections by retailer",
      "e-Invoice (IRN + QR) and e-way bill generation where required",
    ],
    later: ["Payment links for wholesale dues", "Field-sales mobile app"],
  },
  {
    id: "gst",
    tag: "GST",
    title: "Returns-ready GST data, every month",
    body: "Marunthagam prepares, validates and exports. You or your CA file.",
    color: "var(--sun-3)",
    points: [
      "Exact GST maths on every line, identical online and offline",
      "GSTR-1 and GSTR-3B data prepared and exported",
      "HSN summary and B2B / B2C split",
      "Validation before export, so errors show up before your CA sees them",
    ],
    later: ["GSTR-2B reconciliation with your purchases"],
  },
  {
    id: "accounts",
    tag: "ACCOUNTING",
    title: "Books that post themselves",
    body: "Every bill, purchase and payment posts to the ledgers, so the day closes cleanly.",
    color: "var(--amber-ink)",
    points: [
      "Automatic ledger posting from sales, purchases, returns and payments",
      "Cash and bank books, party ledgers and statements",
      "Posted documents are never edited; corrections use reversal entries",
    ],
    later: ["Tally export (vouchers + masters)", "Bank reconciliation from statement import"],
  },
  {
    id: "compliance",
    tag: "COMPLIANCE HELPERS",
    title: "Registers that keep themselves",
    body: "Marunthagam helps you keep records. The pharmacist's legal responsibility stays with the pharmacist.",
    color: "var(--red)",
    points: [
      "Schedule classification on every medicine: H, H1, X, G, OTC",
      "Schedule H1 register built automatically from sales, printable and exportable",
      "Doctor master with registration number for prescriptions",
      "Drug licence and registration expiry reminders",
    ],
    later: ["Schedule X / narcotic register with stricter controls"],
  },
  {
    id: "reports",
    tag: "REPORTS",
    title: "Know today's numbers before you close",
    body: "Sales, cash, margin and dues by branch, on any browser.",
    color: "var(--slate)",
    points: [
      "Owner dashboard: today's sales, cash, margin and outstanding",
      "Sales register by bill, item, customer, doctor, user and branch",
      "Stock valuation and near-expiry reports",
    ],
    later: ["Consolidated multi-branch dashboard for chains", "Owner mobile app"],
  },
  {
    id: "admin",
    tag: "ADMIN & SECURITY",
    title: "One business, many branches, clear permissions",
    body: "Companies, branches, users and permissions, with an audit trail behind every change.",
    color: "var(--ink-2)",
    points: [
      "Companies and branches under one account",
      "Roles built from permissions, not hard-coded job titles",
      "Audit trail of who changed what, when and where",
      "Import centre for items, opening stock, customers, suppliers and outstanding",
    ],
  },
  {
    id: "desktop",
    tag: "DESKTOP & OFFLINE",
    title: "A counter app that doesn't need the internet",
    body: "The desktop app bills from a local copy and syncs each bill exactly once.",
    color: "var(--blue-ink)",
    points: [
      "Offline billing with a local, encrypted database on the counter PC",
      "Safe sync: every bill has its own ID, so duplicates are impossible",
      "Printing without browser dialogs; printer profiles per counter",
      "USB barcode scanners; signed installers and auto-update",
    ],
  },
];
