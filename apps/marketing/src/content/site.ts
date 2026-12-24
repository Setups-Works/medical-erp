/*
 * All copy and links for the marketing page, in one place so the BA can review wording without reading JSX.
 * Honesty rules (docs/product/LANDING_PAGE.md §4): no invented customers, ratings, logos, testimonials or prices;
 * GST is "prepare, validate, export", never "file". Names on product mock-ups are invented.
 */

// TODO(launch): replace with the real contact address, site URL and app URL once the domain is chosen (LANDING_PAGE.md §9).
export const contactEmail = "hello@example.com";
export const siteUrl = "https://meno.example";

export const links = {
  demo: "/contact/",
  pilot: "/pilot/#apply",
  signIn: "/login",
};

/** "Product" mega-menu in the header. */
export const productMenu = [
  { label: "All features", href: "/features/", d: "Every module, from the counter to the books" },
  { label: "Retail edition", href: "/retail/", d: "Fast, keyboard-first counter billing" },
  { label: "Wholesale edition", href: "/wholesale/", d: "Orders, schemes, credit and e-invoice" },
  { label: "Offline billing", href: "/offline/", d: "Keep billing when the internet drops" },
  { label: "GST & compliance", href: "/gst/", d: "Prepare, validate and export, with H1 registers" },
  { label: "Solutions by role", href: "/solutions/", d: "Owner, operator, inventory, accounts, distributor" },
  { label: "Integrations", href: "/integrations/", d: "Scanners, printers, UPI, WhatsApp, Tally" },
  { label: "Security", href: "/security/", d: "How your money, stock and data stay safe" },
];

/** "Resources" dropdown in the header (the reference's second menu). */
export const resourcesMenu = [
  { label: "Live demos", href: "/demo/", d: "Try billing, offline, dashboard and expiry in your browser" },
  { label: "Compare", href: "/compare/", d: "Marunthagam next to five other pharmacy products" },
  { label: "Roadmap", href: "/roadmap/", d: "Phases from foundation to pilot to growth" },
  { label: "Glossary", href: "/glossary/", d: "Pharmacy and GST terms in plain words" },
  { label: "FAQ", href: "/faq/", d: "Straight answers, including what isn't ready yet" },
  { label: "About Marunthagam", href: "/about/", d: "Who builds it and what we believe" },
  { label: "Contact & demo", href: "/contact/", d: "Book a walkthrough or ask a question" },
];

export const mainNav = [
  { label: "Pilot program", href: "/pilot/" },
  { label: "Pricing", href: "/pricing/" },
];

export const utilityNav = [
  { label: "Home", href: "/" },
  { label: "About", href: "/about/" },
  { label: "Contact", href: "/contact/" },
];

/** Hero pill: product facts that rotate, styled like the reference's customer-metric pill. */
export const heroFacts = [
  { key: "Counter", value: "F2 → F10", label: "Bill without touching the mouse", color: "var(--blue)", ink: "var(--blue-ink)" },
  { key: "Offline", value: "Desktop", label: "Billing keeps going when the internet drops", color: "var(--sun-3)", ink: "var(--amber-ink)" },
  { key: "Expiry", value: "FEFO", label: "Earliest-expiry batch picked first", color: "var(--cyan)", ink: "var(--cyan-ink)" },
  { key: "GST", value: "₹0.01", label: "Tax maths exact to the paisa", color: "var(--pink)", ink: "var(--pink-ink)" },
];

export const capabilitiesA = [
  "Counter billing",
  "Batch & expiry",
  "Schedule H1 register",
  "Purchase import",
  "GSTR-1 export",
  "Credit control",
  "e-Invoice",
  "Barcode first",
];
export const capabilitiesB = [
  "Multi-branch",
  "Stock transfer",
  "Expiry returns",
  "Thermal printing",
  "Owner dashboard",
  "Schemes & free qty",
  "Audit trail",
  "Tally export",
];

export const editions = [
  {
    tag: "RETAIL",
    href: "/retail/",
    title: "Counter billing that keeps the queue moving",
    body: "Search by name, salt or barcode, pick the right batch and print in seconds — even offline.",
    art: "stripes--blue",
    ink: "var(--blue-ink)",
    mockTitle: "BILL #R-1042",
    rows: [
      { a: "Paracetamol 650 · 15s", b: "₹30.60" },
      { a: "Azithromycin 500 · 3s", b: "₹119.50" },
      { a: "Payment", b: "UPI" },
    ],
  },
  {
    tag: "WHOLESALE",
    href: "/wholesale/",
    title: "Orders, schemes and credit, under control",
    body: "Price lists, free-quantity schemes and credit limits checked on every order to your retailers.",
    art: "stripes--pink",
    ink: "var(--pink-ink)",
    mockTitle: "ORDER · KAVERI MEDICALS",
    rows: [
      { a: "Scheme 10 + 1", b: "Applied" },
      { a: "Credit used", b: "₹42,300 / 60k" },
      { a: "e-Invoice", b: "Ready" },
    ],
  },
  {
    tag: "INVENTORY",
    href: "/features/#inventory",
    title: "Every strip accounted for, batch by batch",
    body: "Stock moves only through a ledger, so what the screen says is what the shelf holds.",
    art: "stripes--cyan",
    ink: "var(--cyan-ink)",
    mockTitle: "NEAR EXPIRY · 60 DAYS",
    rows: [
      { a: "Cefixime 200 · CF2291", b: "18 strips" },
      { a: "Pantoprazole 40 · PT0817", b: "6 strips" },
      { a: "Action", b: "Return to supplier" },
    ],
  },
  {
    tag: "GST & ACCOUNTS",
    href: "/features/#gst",
    title: "Returns-ready books without the late nights",
    body: "Ledgers post themselves from bills. Marunthagam prepares and exports GSTR-1 and 3B data for your CA.",
    art: "",
    ink: "var(--amber-ink)",
    mockTitle: "GSTR-1 · NOVEMBER",
    rows: [
      { a: "B2B invoices", b: "214" },
      { a: "B2C summary", b: "Validated" },
      { a: "Export", b: "JSON ✓" },
    ],
  },
];

export const connections = {
  left: [
    { a: "Bc", n: "Barcode scanner", c: "var(--ink)" },
    { a: "Th", n: "Thermal printer", c: "var(--ink-2)" },
    { a: "A4", n: "A4 / A5 print", c: "var(--slate)" },
    { a: "Up", n: "UPI QR", c: "var(--green-ink)" },
    { a: "Cs", n: "Distributor CSV", c: "var(--blue-ink)" },
    { a: "Xl", n: "Excel import", c: "var(--green)" },
    { a: "Wa", n: "WhatsApp share", c: "var(--green-ink)" },
    { a: "Sm", n: "SMS", c: "var(--cyan-ink)" },
  ],
  right: [
    { a: "G1", n: "GSTR-1", c: "var(--amber-ink)" },
    { a: "3B", n: "GSTR-3B", c: "var(--amber-ink)" },
    { a: "2B", n: "GSTR-2B match", c: "var(--pink-ink)" },
    { a: "IRN", n: "e-Invoice", c: "var(--blue)" },
    { a: "EW", n: "e-Way bill", c: "var(--blue-ink)" },
    { a: "Tx", n: "Tally export", c: "var(--ink)" },
    { a: "Pd", n: "PDF bills", c: "var(--red-ink)" },
    { a: "Bk", n: "Bank statement", c: "var(--slate)" },
  ],
};

export const principles = [
  {
    cat: "POSTED BILLS",
    stat: "0 edits",
    label: "A saved bill is never changed or deleted. Mistakes are reversed with a credit note, so the trail stays clean.",
    bg: "linear-gradient(160deg,#3B4A6B,#1B1F25)", // design-ok: illustration gradient
  },
  {
    cat: "STOCK",
    stat: "1 ledger",
    label: "Every sale, purchase, return and transfer writes a movement row. Stock is never typed over.",
    bg: "linear-gradient(160deg,#2F5D4A,#14201A)", // design-ok: illustration gradient
  },
  {
    cat: "MONEY & TAX",
    stat: "₹0.01",
    label: "Exact decimal maths for GST, discounts and schemes, identical online and offline.",
    bg: "linear-gradient(160deg,#6B4A3B,#1F1714)", // design-ok: illustration gradient
  },
  {
    cat: "YOUR DATA",
    stat: "1 tenant",
    label: "Each business sees only its own data, enforced in the database — not just the screen.",
    bg: "linear-gradient(160deg,#4A3B6B,#17141F)", // design-ok: illustration gradient
  },
  {
    cat: "ACCOUNTABILITY",
    stat: "100%",
    label: "Of changes to masters and posted documents are audited: who, what, when and at which branch.",
    bg: "linear-gradient(160deg,#7A3B5C,#231520)", // design-ok: illustration gradient
  },
];

export const faqs = [
  {
    q: "What is Marunthagam?",
    a: "Marunthagam is pharmacy management software for India: one platform with a Retail edition for medical shops and a Wholesale edition for distributors, sharing masters, batch-wise inventory, GST, accounting and reports.",
  },
  {
    q: "Does billing really work without internet?",
    a: "Yes, on the Marunthagam desktop app. Bills are saved on the counter PC with their own IDs and sync safely to the cloud when the connection is back, without creating duplicates.",
  },
  {
    q: "Does Marunthagam file my GST returns?",
    a: "No. Marunthagam prepares and validates your GST data and exports GSTR-1 and GSTR-3B files for you or your CA to upload. Filing stays with you.",
  },
  {
    q: "How does it help with Schedule H, H1 and X medicines?",
    a: "Medicines carry their schedule, the bill asks for prescription details where needed, and the H1 register builds itself from sales. Marunthagam helps you keep records; the pharmacist's legal responsibility stays with the pharmacist.",
  },
  {
    q: "Can I bring data from my current software?",
    a: "Yes. Items, opening stock, customers, suppliers and outstanding can be imported from Excel or CSV during onboarding, and distributor purchase files can be imported with item mapping that remembers your codes.",
  },
  {
    q: "Is there a mobile app?",
    a: "An owner app and a field-sales app are planned for later. Today the web app works on any browser, and the desktop app runs your counters.",
  },
  {
    q: "How much does it cost?",
    a: "Pricing isn't published yet. Pilot pharmacies get early access while we finalise plans — book a demo and we'll walk you through it.",
  },
  {
    q: "Is my data safe?",
    a: "Each business is isolated at the database level, every change is audited, money and stock rules are enforced on the server, and backups run daily.",
  },
];

export const footer = [
  {
    h: "PRODUCT",
    links: [
      { l: "All features", href: "/features/" },
      { l: "Retail edition", href: "/retail/" },
      { l: "Wholesale edition", href: "/wholesale/" },
      { l: "Offline billing", href: "/offline/" },
      { l: "GST & compliance", href: "/gst/" },
      { l: "Solutions by role", href: "/solutions/" },
      { l: "Integrations", href: "/integrations/" },
      { l: "Security", href: "/security/" },
    ],
  },
  {
    h: "COMPANY",
    links: [
      { l: "About", href: "/about/" },
      { l: "Pilot program", href: "/pilot/" },
      { l: "Roadmap", href: "/roadmap/" },
      { l: "Compare", href: "/compare/" },
      { l: "Pricing", href: "/pricing/" },
      { l: "Contact", href: "/contact/" },
    ],
  },
  {
    h: "SUPPORT",
    links: [
      { l: "Book a demo", href: "/contact/" },
      { l: "Live demos", href: "/demo/" },
      { l: "Glossary", href: "/glossary/" },
      { l: "FAQ", href: "/faq/" },
      { l: "Sign in", href: "/login" },
    ],
  },
  {
    h: "LEGAL",
    links: [
      { l: "Privacy policy", href: "/privacy/" },
      { l: "Terms of use", href: "/terms/" },
    ],
  },
];
