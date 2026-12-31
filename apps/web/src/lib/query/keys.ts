/** Query key factory (append-only, sectioned by owner; apps/web AGENTS.md). */
export const keys = {
  // auth — Meyyarivu / Nitheesh
  session: ["session"] as const,
  signupOptions: ["auth", "signup-options"] as const,
  verification: ["auth", "verification"] as const,
  // tenant health (/admin/health, PLT-40)
  health: { report: ["health", "report"] as const },
  // public accessibility statement (/accessibility, PLT-42)
  accessibility: { statement: ["accessibility", "statement"] as const },
  // public trust centre (/trust, SEC-18)
  trustCentre: ["trust-centre"] as const,
  // public responsible-disclosure policy (/security/disclosure, SEC-16)
  disclosure: { policy: ["disclosure", "policy"] as const },
  // public service status and the in-app banner (/status, ADM-16)
  serviceStatus: ["status", "page"] as const,
  // where the person is signed in, and this computer's registration (/admin/devices, PLT-11)
  signInSessions: ["auth", "sessions"] as const,
  thisDevice: ["devices", "this-computer"] as const,
  tenantBills: ["admin", "billing"] as const,
  retention: ["admin", "retention"] as const,
  support: {
    help: ["support", "help"] as const,
    list: (staff: boolean) => ["support", "list", staff] as const,
    thread: (staff: boolean, id: string) => ["support", "thread", staff, id] as const,
  },
  delivery: (branchId: string) => ["sales", "delivery", branchId] as const,
  tracking: { order: (token: string) => ["tracking", "order", token] as const, rider: (token: string) => ["tracking", "rider", token] as const },
  fleet: {
    all: ["sales", "delivery", "fleet"] as const,
    one: (branchId: string) => ["sales", "delivery", "fleet", branchId] as const,
    performance: (branchId: string, from: string, to: string) => ["sales", "delivery", "fleet", branchId, "performance", from, to] as const,
    quote: (branchId: string, pincode: string, amount: string) => ["sales", "delivery", "fleet", branchId, "quote", pincode, amount] as const,
  },
  backups: ["admin", "backups"] as const,
  branding: ["admin", "branding"] as const,
  sandbox: ["admin", "sandbox"] as const,
  analyticsReport: (kind: string, filters: Record<string, string | undefined>) => ["reports", "analytics", kind, filters] as const,
  licenseHistory: ["admin", "license", "history"] as const,
  commissionReport: (filter: Record<string, string | undefined>, page: number) => ["commission-report", filter, page] as const,
  commissionVouchers: ["accounting", "commission-vouchers"] as const,
  licenseStatus: ["admin", "license", "status"] as const,
  loyaltyProgram: ["crm", "loyalty-program"] as const,
  loyaltyEntries: (partyId: string) => ["crm", "loyalty-entries", partyId] as const,
  offers: { all: ["crm", "offers"] as const, options: ["crm", "offers", "options"] as const, list: (filter: Record<string, unknown>, page: number) => ["crm", "offers", "list", filter, page] as const, usage: (from: string, to: string) => ["crm", "offers", "usage", from, to] as const },
  giftVouchers: { all: ["crm", "vouchers"] as const, options: ["crm", "vouchers", "options"] as const, list: (filter: Record<string, unknown>, page: number) => ["crm", "vouchers", "list", filter, page] as const, one: (id: string) => ["crm", "vouchers", "one", id] as const, usable: (partyId: string, branchId: string | undefined) => ["crm", "vouchers", "usable", partyId, branchId] as const },
  segments: ["crm", "segments"] as const,
  segmentMembers: (id: string) => ["crm", "segments", id, "members"] as const,
  memberships: ["crm", "memberships"] as const,
  crmDashboard: (days: number) => ["crm", "dashboard", days] as const,
  complaints: ["crm", "complaints"] as const,
  tickets: { all: ["crm", "tickets"] as const, options: ["crm", "tickets", "options"] as const, list: (f: Record<string, string>, page: number) => ["crm", "tickets", "list", f, page] as const, one: (id: string) => ["crm", "tickets", "one", id] as const },
  dose: { all: ["crm", "dose"] as const, settings: ["crm", "dose", "settings"] as const, list: (q: string, page: number) => ["crm", "dose", "list", q, page] as const, suggestions: (partyId: string) => ["crm", "dose", "suggestions", partyId] as const, messages: (id: string) => ["crm", "dose", "messages", id] as const },
  feedback: { all: ["crm", "feedback"] as const, settings: ["crm", "feedback", "settings"] as const, list: (status: string, maxRating: string, page: number) => ["crm", "feedback", "list", status, maxRating, page] as const, form: (token: string) => ["crm", "feedback", "form", token] as const },
  customerBenefits: (id: string) => ["crm", "benefits", id] as const,
  campaigns: ["crm", "campaigns"] as const,
  followUps: ["crm", "follow-ups"] as const,
  refills: ["crm", "refills"] as const,
  greetings: ["crm", "greetings"] as const,
  complianceActivity: (from: string, to: string) => ["compliance", "activity", from, to] as const,
  zoho: ["accounting", "zoho"] as const,
  whatsappConnection: ["notification", "whatsapp-connection"] as const,
  whatsappLinkedDevice: ["notification", "whatsapp-linked-device"] as const,
  invoiceShare: ["crm", "invoice-share"] as const,
  gstReturns: (kind: string, period: string, companyId: string) => ["gst", "returns", kind, period, companyId] as const,
  scheduleX: ["compliance", "schedule-x"] as const,
  paymentGateway: ["integrations", "payment-gateway"] as const,
  controlledStock: (from: string, to: string, schedule: string) => ["compliance", "controlled-stock", from, to, schedule] as const,
  financeRegisters: (name?: string) => (name ? (["finance-registers", name] as const) : (["finance-registers"] as const)),
  wholesalePlanning: (name?: string) => (name ? (["wholesale-planning", name] as const) : (["wholesale-planning"] as const)),
  dataHealth: ["admin", "data-health"] as const,
  offlineBills: ["devices", "offline-bills"] as const,
  thisDeviceStatus: (id: string) => ["devices", "this-computer", id] as const,
  invitation: (token: string) => ["auth", "invitation", token] as const,

  // onboarding — Nitheesh (backend) / Meyyarivu
  onboarding: {
    all: ["onboarding"] as const,
    checklist: ["onboarding", "checklist"] as const,
    options: ["onboarding", "options"] as const,
    step: (step: string) => ["onboarding", "step", step] as const,
    readiness: ["onboarding", "go-live"] as const,
    // set-up help (tenancy /api/v1/onboarding/help, AUT-14)
    help: ["onboarding", "help"] as const,
    helpEvents: (size: number) => ["onboarding", "help", "events", size] as const,
  },

  // notification centre and alert rules (notification /api/v1/notifications, /api/v1/alert-rules, NTF-01, NTF-05) — Nitheesh
  notifications: {
    all: ["notifications"] as const,
    list: (unread: boolean, page: number) => ["notifications", "list", unread, page] as const,
    unread: ["notifications", "unread-count"] as const,
    rules: ["notifications", "rules"] as const,
    myChoices: ["notifications", "rules", "mine"] as const,
    roleChoices: ["notifications", "rules", "roles"] as const,
    channels: ["notifications", "rules", "channels"] as const,
    myChannels: ["notifications", "rules", "channels", "mine"] as const,
    roleChannels: ["notifications", "rules", "channels", "roles"] as const,
  },

  // email notification settings (notification /api/v1/email-settings, NTF-02)
  emailSettings: {
    all: ["email-settings"] as const,
  },

  // return inspection (returns /api/v1/return-inspections, RET-08) — Ashok
  returnInspection: {
    all: ["return-inspection"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["return-inspection", "list", filter, page] as const,
    options: ["return-inspection", "options"] as const,
  },

  // devices (sync /api/v1/sync/devices, AUT-11) — Nitheesh
  devices: {
    options: ["devices", "options"] as const,
    list: ["devices", "list"] as const,
    printerProfiles: ["devices", "printer-profiles"] as const,
    counters: ["devices", "counters"] as const,
  },

  // the business's plan and trial (tenancy /api/v1/subscription, PLT-14) — Nitheesh
  subscription: { plan: ["subscription", "plan"] as const },

  // the business's license (subscription /api/v1/license, LIC-03) — Nitheesh
  license: {
    state: ["license", "state"] as const,
  },

  // practice mode (tenancy /api/v1/onboarding/practice, AUT-12) — Nitheesh
  practice: {
    state: ["practice", "state"] as const,
  },

  // team (identity invitations) — Nitheesh
  team: {
    options: ["team", "options"] as const,
    invitations: ["team", "invitations"] as const,
  },

  // users, roles, permissions (identity /admin) — Nitheesh
  me: ["auth", "me"] as const,
  users: {
    all: ["users"] as const,
    options: ["users", "options"] as const,
    list: (q: string, status: string) => ["users", "list", q, status] as const,
  },
  roles: {
    all: ["roles"] as const,
    list: ["roles", "list"] as const,
    detail: (code: string) => ["roles", "detail", code] as const,
    catalogue: ["roles", "catalogue"] as const,
    discountLimits: ["roles", "discount-limits"] as const,
  },

  // Settings home (tenancy /api/v1/settings, PLT-13) — Nitheesh
  settings: ["settings"] as const,

  // number series (tenancy /api/v1/number-series, PLT-05) — Nitheesh
  // firms (tenancy /api/v1/firms, PLT-02) and branch settings (tenancy /api/v1/branches, PLT-03) — Nitheesh
  // company profile (tenancy /api/v1/company-profile, /admin/company) — Nitheesh
  companyProfile: {
    all: ["companyProfile"] as const,
    options: ["companyProfile", "options"] as const,
    detail: ["companyProfile", "detail"] as const,
  },
  firms: {
    all: ["firms"] as const,
    options: ["firms", "options"] as const,
    list: ["firms", "list"] as const,
  },
  branches: {
    all: ["branches"] as const,
    options: ["branches", "options"] as const,
    storePage: (id: string) => ["branches", "store-page", id] as const,
    publicPage: (slug: string) => ["store-page", slug] as const,
    list: (companyId: string | undefined, page: number) => ["branches", "list", companyId, page] as const,
  },
  numberSeries: {
    all: ["number-series"] as const,
    options: ["number-series", "options"] as const,
    list: (filter: Record<string, string | boolean | undefined>, page: number) => ["number-series", "list", filter, page] as const,
  },

  // GST configuration (taxation /api/v1/gst/registrations, /tax-rates, /hsn-rates, GST-09) — Gokul
  gst: {
    registrations: ["gst", "registrations"] as const,
    taxRates: ["gst", "tax-rates"] as const,
    taxRateList: (filter: Record<string, string | boolean | undefined>, page: number) => ["gst", "tax-rates", "list", filter, page] as const,
    taxRateChoices: ["gst", "tax-rates", "choices"] as const,
    taxRatePresets: ["gst", "tax-rate-presets"] as const,
    hsnRates: ["gst", "hsn-rates"] as const,
    hsnRateList: (filter: Record<string, string | boolean | undefined>, page: number) => ["gst", "hsn-rates", "list", filter, page] as const,
    // GST rate changes (/api/v1/gst/rate-changes, GST-15)
    rateChanges: ["gst", "rate-changes"] as const,
    rateChangeList: (filter: Record<string, string | undefined>, page: number) => ["gst", "rate-changes", "list", filter, page] as const,
    rateChange: (id: string) => ["gst", "rate-changes", "detail", id] as const,
  },

  // reference lookups (PLT-22, ADR-0021) — Nitheesh
  reference: {
    pincode: (pin: string) => ["reference", "pincode", pin] as const,
  },

  // doctor master (compliance /api/v1/doctors, PTY-05, PTY-32)
  compliance: {
    all: ["compliance"] as const,
    doctorOptions: ["compliance", "doctors", "options"] as const,
    rxGate: (branchId: string, itemIds: readonly string[], prescriptionId: string, invoiceId: string) => ["compliance", "rx-gate", branchId, itemIds, prescriptionId, invoiceId] as const,
    doctors: (filter: { q?: string; active?: boolean }, page: number) => ["compliance", "doctors", "list", filter, page] as const,
    // pharmacist master (/api/v1/pharmacists, CMP-04)
    pharmacistOptions: ["compliance", "pharmacists", "options"] as const,
    pharmacists: (filter: { q?: string; status?: string; branchId?: string }, page: number) => ["compliance", "pharmacists", "list", filter, page] as const,
    // NPPA ceiling prices and the MRP check (CMP-12)
    ceilingOptions: ["compliance", "ceiling", "options"] as const,
    ceilings: (filter: { q?: string; active?: boolean }, page: number) => ["compliance", "ceiling", "list", filter, page] as const,
    mrpCheck: (status: string, page: number) => ["compliance", "ceiling", "mrp-check", status, page] as const,
    // Schedule H / H1 register (/api/v1/compliance/registers, CMP-01)
    registerOptions: ["compliance", "register", "options"] as const,
    registerEntries: (filter: Record<string, string | undefined>, page: number, size: number) => ["compliance", "register", "entries", filter, page, size] as const,
    // banned / recalled drugs (/api/v1/compliance/banned-drugs, CAT-12)
    bannedOptions: ["compliance", "banned-drugs", "options"] as const,
    bannedMatches: ["compliance", "banned-drugs", "matches"] as const,
    banned: (filter: Record<string, string | undefined>, page: number) => ["compliance", "banned-drugs", "list", filter, page] as const,
    // restricted medicine alerts (/api/v1/compliance/restricted-alerts, CMP-09)
    alertOptions: ["compliance", "restricted-alerts", "options"] as const,
    alerts: (filter: Record<string, string | boolean | undefined>, page: number) => ["compliance", "restricted-alerts", "list", filter, page] as const,
  },

  // warehouses of a branch (tenancy /api/v1/warehouses, MKT-06)
  warehouses: {
    all: ["warehouses"] as const,
    settings: ["warehouses", "settings"] as const,
    list: (filter: Record<string, string | boolean | undefined>) => ["warehouses", "list", filter] as const,
    // stock per location (inventory /api/v1/stock/locations, MKT-06)
    stock: (filter: Record<string, string | boolean | undefined>, page: number) => ["warehouses", "stock", filter, page] as const,
  },

  // medicine master (catalog /api/v1/items, CAT-01)
  catalog: {
    search: (q: string) => ["catalog", "search", q] as const,
    all: ["catalog"] as const,
    options: ["catalog", "options"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["catalog", "list", filter, page] as const,
    detail: (id: string) => ["catalog", "detail", id] as const,
    drugReference: (id: string) => ["catalog", "drug-reference", id] as const,
    discontinued: (q: string | undefined, page: number) => ["catalog", "discontinued", q ?? "", page] as const,
    pick: (q: string) => ["catalog", "pick", q] as const,
    history: (id: string) => ["catalog", "history", id] as const,
    addOptions: ["catalog", "add-options"] as const,
    hsnCodes: ["catalog", "hsn-codes"] as const,
    hsnTax: (hsn: string) => ["catalog", "hsn-tax", hsn] as const,
    reference: (q: string) => ["catalog", "reference", q] as const,
    profile: (id: string) => ["catalog", "profile", id] as const,
    barcodeKinds: ["catalog", "barcode-kinds"] as const,
    labelOptions: ["catalog", "label-options"] as const,
    itemBarcodes: (id: string) => ["catalog", "item-barcodes", id] as const,
    labelBatches: (id: string) => ["catalog", "label-batches", id] as const,
    bundles: (filter: Record<string, string | boolean | undefined>, page: number) => ["catalog", "bundles", "list", filter, page] as const,
    bundleOptions: ["catalog", "bundles", "options"] as const,
    barcodes: (filter: Record<string, string | undefined>, page: number) => ["catalog", "barcodes", filter, page] as const,
    substitutes: (id: string) => ["catalog", "substitutes", id] as const,
    categories: ["catalog", "categories"] as const,
    storage: ["catalog", "storage"] as const,
    images: (itemId: string) => ["catalog", "images", itemId] as const,
    imageBlob: (itemId: string, imageId: string) => ["catalog", "image-blob", itemId, imageId] as const,
    coldChain: (filter: Record<string, string | boolean | undefined>, page: number) => ["catalog", "cold-chain", filter, page] as const,
    manufacturers: (filter: Record<string, string | boolean | undefined>, page: number) => ["catalog", "manufacturers", filter, page] as const,
    unitConversions: ["catalog", "unit-conversions"] as const,
    unitChoices: ["catalog", "units", "choices"] as const,
    units: (filter: Record<string, string | boolean | undefined>, page: number) => ["catalog", "units", filter, page] as const,
    schedules: ["catalog", "drug-schedules"] as const,
    brandOptions: ["catalog", "brand-options"] as const,
    brands: (filter: Record<string, string | boolean | undefined>, page: number) => ["catalog", "brands", filter, page] as const,
    saltOptions: ["catalog", "salt-options"] as const,
    salts: (filter: Record<string, string | number | boolean | undefined>, page: number) => ["catalog", "salts", filter, page] as const,
    compositions: (filter: Record<string, string | boolean | undefined>, page: number) => ["catalog", "compositions", filter, page] as const,
  },

  // inventory dashboard (inventory /api/v1/dashboard/inventory, DSH-04) — Meyyarivu
  inventory: {
    all: ["inventory"] as const,
    dashboard: ["inventory", "dashboard"] as const,
    stock: (filter: Record<string, string | undefined>, page: number) => ["inventory", "stock", filter, page] as const,
    batches: (itemId: string) => ["inventory", "stock", "batches", itemId] as const,
    movements: (itemId: string, page: number) => ["inventory", "stock", "movements", itemId, page] as const,
    batchStock: (filter: Record<string, string | undefined>, page: number) => ["inventory", "batch-stock", filter, page] as const,
    branches: ["inventory", "stock", "branches"] as const,
    batch: (id: string) => ["inventory", "batch", id] as const,
    batchLedger: (id: string, page: number) => ["inventory", "batch", id, "movements", page] as const,
    recalls: (filter: Record<string, string | undefined>, page: number) => ["inventory", "recalls", filter, page] as const,
    ledger: (filter: Record<string, string | undefined>, page: number) => ["inventory", "ledger", filter, page] as const,
    expiry: (filter: Record<string, string | undefined>, page: number) => ["inventory", "expiry", filter, page] as const,
    damaged: (filter: Record<string, string | undefined>, page: number) => ["inventory", "damaged", filter, page] as const,
    adjustments: ["inventory", "adjustments"] as const,
    adjustmentList: (filter: Record<string, string | undefined>, page: number) => ["inventory", "adjustments", "list", filter, page] as const,
    adjustment: (id: string) => ["inventory", "adjustments", "detail", id] as const,
    adjustmentReasons: ["inventory", "adjustment-reasons"] as const,
    pickBatches: (q: string, branchId: string) => ["inventory", "pick-batches", q, branchId] as const,
    racks: (filter: Record<string, string | boolean | undefined>, page: number) => ["inventory", "racks", filter, page] as const,
    activeRacks: ["inventory", "racks", "active"] as const,
    rackItems: (id: string, page: number) => ["inventory", "racks", "items", id, page] as const,
    itemRacks: (itemId: string) => ["inventory", "racks", "of-item", itemId] as const,
    stockByCategory: (branchId: string | undefined) => ["inventory", "batch-categories", "stock", branchId ?? "all"] as const,
    batchCategories: (filter: Record<string, string | boolean | undefined>, page: number) => ["inventory", "batch-categories", filter, page] as const,
    lowStock: (filter: Record<string, string | undefined>, page: number) => ["inventory", "low-stock", "list", filter, page] as const,
    reorderLevels: (filter: Record<string, string | undefined>, page: number) => ["inventory", "low-stock", "levels", filter, page] as const,
    nonMoving: (filter: Record<string, string | undefined>, page: number) => ["inventory", "non-moving", filter, page] as const,
    fastMoving: (filter: Record<string, string | undefined>, page: number) => ["inventory", "fast-moving", filter, page] as const,
    aging: (filter: Record<string, string | undefined>, page: number) => ["inventory", "aging", filter, page] as const,
    valuation: (filter: Record<string, string | undefined>, page: number) => ["inventory", "valuation", filter, page] as const,
    reconciliation: (filter: Record<string, string | undefined>, page: number) => ["inventory", "reconciliation", "list", filter, page] as const,
    reconciliationRuns: (page: number) => ["inventory", "reconciliation", "runs", page] as const,
  },

  // customer credit limit (party + reporting /api/v1/credit/customers, PTY-07)
  credit: {
    all: ["credit"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["credit", "list", filter, page] as const,
    history: (id: string) => ["credit", "history", id] as const,
    overrides: (id: string) => ["credit", "overrides", id] as const,
    standing: (id: string) => ["credit", "standing", id] as const,
  },
  // free-quantity schemes (pricing /api/v1/free-qty-schemes, PRC-04)
  pricing: {
    schemesAll: ["pricing", "free-qty-schemes"] as const,
    schemes: (filter: Record<string, string | undefined>, page: number) => ["pricing", "free-qty-schemes", filter, page] as const,
    // trade schemes (/api/v1/trade-schemes, PRC-05 / PRC-10 / WHS-08)
    tradeAll: ["pricing", "trade-schemes"] as const,
    trade: (filter: Record<string, string | undefined>, page: number) => ["pricing", "trade-schemes", filter, page] as const,
  },

  // prescription vault (compliance /api/v1/prescriptions, CMP-03 / SEC-17)
  prescriptions: {
    all: ["prescriptions"] as const,
    options: ["prescriptions", "options"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["prescriptions", "list", filter, page] as const,
    detail: (id: string, purpose: string) => ["prescriptions", "detail", id, purpose] as const,
    policy: ["prescriptions", "policy"] as const,
    // prescription-linked billing (POS-06): one prescription as the counter needs it
    billing: (id: string) => ["prescriptions", "billing", id] as const,
  },

  // supplier payments (payment /api/v1/supplier-payments, ACC-02) — Nitheesh
  payment: {
    all: ["payment"] as const,
    options: ["payment", "options"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["payment", "list", filter, page] as const,
    detail: (id: string) => ["payment", "detail", id] as const,
  },
  receipt: {
    all: ["receipt"] as const,
    options: ["receipt", "options"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["receipt", "list", filter, page] as const,
    detail: (id: string) => ["receipt", "detail", id] as const,
    bounce: (id: string) => ["receipt", "bounce", id] as const,
    bounces: (customerId: string) => ["receipt", "bounces", customerId] as const,
    bounceOptions: ["receipt", "bounce-options"] as const,
    collectCustomers: ["receipt", "collect", "customers"] as const,
    collectInvoices: (customerId: string, branchId: string) => ["receipt", "collect", "invoices", customerId, branchId] as const,
  },
  // customer history, "customer 360" (reporting /api/v1/customers/{id}/history, CRM-01)
  crm: {
    all: ["crm"] as const,
    historySummary: (id: string) => ["crm", "history-summary", id] as const,
    historyBills: (id: string, filter: Record<string, string | undefined>, page: number) => ["crm", "history-bills", id, filter, page] as const,
    historyReturns: (id: string, filter: Record<string, string | undefined>, page: number) => ["crm", "history-returns", id, filter, page] as const,
    historyPrescriptions: (id: string, purpose: string, page: number) => ["crm", "history-prescriptions", id, purpose, page] as const,
  },
  // party masters (party /api/v1/suppliers, PTY-01) — Prakalya
  party: {
    all: ["party"] as const,
    suppliers: (filter: Record<string, string | boolean | undefined>, page: number) => ["party", "suppliers", filter, page] as const,
    customers: (filter: Record<string, string | boolean | undefined>, page: number) => ["party", "customers", filter, page] as const,
    supplier: (id: string) => ["party", "supplier", id] as const,
    supplierLedger: (id: string, filter: Record<string, string | undefined>, page: number) => ["party", "supplier-ledger", id, filter, page] as const,
    customerLedger: (id: string, filter: Record<string, string | undefined>, page: number) => ["party", "customer-ledger", id, filter, page] as const,
    supplierOutstanding: (id: string, filter: Record<string, string | undefined>, page: number) => ["party", "supplier-outstanding", id, filter, page] as const,
    balances: (kind: string, q: string, asOf: string, overdueOnly: boolean, page: number) => ["party", "balances", kind, q, asOf, overdueOnly, page] as const,
    statementChannels: (kind: string, id: string) => ["party", "statement-channels", kind, id] as const,
    customerOutstanding: (id: string, filter: Record<string, string | undefined>, page: number) => ["party", "customer-outstanding", id, filter, page] as const,
    customerHealth: (id: string) => ["party", "customer-health", id] as const,
    interest: (id: string) => ["party", "interest", id] as const,
    tax: (id: string) => ["party", "tax", id] as const,
    reminders: (id: string) => ["party", "reminders", id] as const,
    msmePayables: ["party", "msme-payables"] as const,
    interestReport: (id: string) => ["party", "interest-report", id] as const,
    roleLink: (id: string) => ["party", "role-link", id] as const,
    netPosition: (id: string) => ["party", "net-position", id] as const,
    adjustments: (kind: string, customerId: string) => ["party", "adjustments", kind, customerId] as const,
    contraAvailable: (id: string) => ["party", "contra-available", id] as const,
    salesSetup: (id: string) => ["party", "sales-setup", id] as const,
    supplierBank: (id: string) => ["party", "supplier-bank", id] as const,
    customer: (id: string) => ["party", "customer", id] as const,
    options: ["party", "options"] as const,
    // party merge (PTY-31)
    mergeCandidates: (kind: string, q: string, page: number) => ["party", "merge-candidates", kind, q, page] as const,
    mergePreview: (keepId: string, mergeId: string) => ["party", "merge-preview", keepId, mergeId] as const,
  },

  // supplier purchase register (reporting /api/v1/reports/purchase, RPT-03) — Nitheesh
  // invoice validation (taxation /api/v1/gst/validation, GST-11)
  gstValidation: {
    all: ["gst-validation"] as const,
    invoices: (filter: Record<string, string | undefined>, page: number) => ["gst-validation", "invoices", filter, page] as const,
    invoice: (id: string) => ["gst-validation", "invoice", id] as const,
    masters: ["gst-validation", "masters"] as const,
  },
  // HSN summary (taxation /api/v1/gst/hsn-summary, GST-02)
  hsnSummary: {
    all: ["hsn-summary"] as const,
    options: ["hsn-summary", "options"] as const,
    report: (filter: Record<string, string | undefined>) => ["hsn-summary", "report", filter] as const,
  },

  customerGroups: ["customer-groups"] as const,
  customerGroupOptions: ["customer-groups", "options"] as const,
  priceLists: ["price-lists"] as const,
  priceRates: (id: string, q: string | undefined, page: number) => ["price-lists", id, q, page] as const,
  partyTerms: (id: string) => ["party-terms", id] as const,
  partyTransport: (id: string) => ["party-transport", id] as const,
  bankAccounts: ["bank-accounts"] as const,
  cardTerminals: ["card-terminals"] as const,
  ifsc: (code: string) => ["reference", "ifsc", code] as const,
  reports: {
    all: ["reports"] as const,
    centre: ["reports", "centre"] as const,
    supplierPurchases: (supplierId: string, filter: Record<string, string | undefined>, page: number) => ["reports", "purchase", supplierId, "invoices", filter, page] as const,
    supplierPurchaseItems: (supplierId: string, filter: Record<string, string | undefined>, page: number) => ["reports", "purchase", supplierId, "items", filter, page] as const,
    // purchase history, all suppliers (RPT-03)
    purchaseInvoices: (filter: Record<string, string | undefined>, page: number) => ["reports", "purchase", "all", "invoices", filter, page] as const,
    discountItems: (filter: Record<string, string | undefined>, page: number) => ["reports", "discounts", "items", filter, page] as const,
    discountUsers: (filter: Record<string, string | undefined>, page: number) => ["reports", "discounts", "users", filter, page] as const,
    batchSales: (filter: Record<string, string | undefined>, page: number) => ["reports", "sales", "batches", filter, page] as const,
    batchRecipients: (filter: Record<string, string | undefined>, page: number) => ["reports", "sales", "batches", "recipients", filter, page] as const,
    purchaseItems: (filter: Record<string, string | undefined>, page: number) => ["reports", "purchase", "all", "items", filter, page] as const,
    exceptions: (view: string, filter: Record<string, string | undefined>, page: number) => ["reports", "exceptions", view, filter, page] as const,
    groups: (filter: Record<string, string | undefined>, page: number) => ["reports", "groups", filter, page] as const,
    paymentBehaviour: (filter: Record<string, string | undefined>, page: number) => ["reports", "payment-behaviour", filter, page] as const,
    profit: (view: string, filter: Record<string, string | undefined>, page: number) => ["reports", "profit", view, filter, page] as const,
    outstandingGroups: (filter: Record<string, string | undefined>) => ["reports", "outstanding", "groups", filter] as const,
    salesRegister: (view: string, filter: Record<string, string | undefined>, page: number) => ["reports", "sales", "register", view, filter, page] as const,
    salesItems: (filter: Record<string, string | undefined>, page: number) => ["reports", "sales", "items", filter, page] as const,
    purchaseSuppliers: (filter: Record<string, string | undefined>, page: number) => ["reports", "purchase", "all", "suppliers", filter, page] as const,
  },

  // the books (accounting /api/v1/accounting, ACC-03, ACC-06, ACC-08)
  books: {
    all: ["books"] as const,
    chart: ["books", "chart"] as const,
    cashEntries: (type: string, from: string, to: string) => ["books", "cash-entries", type, from, to] as const,
    ledgers: (kind: string, q: string, asOn: string) => ["books", "ledgers", kind, q, asOn] as const,
    book: (id: string, from: string, to: string) => ["books", "book", id, from, to] as const,
    trial: (asOn: string) => ["books", "trial", asOn] as const,
    voucher: (id: string) => ["books", "voucher", id] as const,
    postingRules: ["books", "posting-rules"] as const,
    moneyBook: (kind: string, from: string, to: string) => ["books", "money-book", kind, from, to] as const,
    dayBook: (from: string, to: string, type: string, page: number) => ["books", "day-book", from, to, type, page] as const,
    bankDashboard: ["books", "bank-dashboard"] as const,
    bankEntries: (ledgerId: string, cleared: boolean, page: number) => ["books", "bank-entries", ledgerId, cleared, page] as const,
  },
  journal: {
    all: ["journal"] as const,
    options: ["journal", "options"] as const,
    templates: ["journal", "templates"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["journal", "list", filter, page] as const,
    one: (id: string) => ["journal", "one", id] as const,
  },
  patientHistory: { all: ["patient-history"] as const, one: (id: string, purpose: string, page: number) => ["patient-history", id, purpose, page] as const },
  licenceRegister: { all: ["licence-register"] as const, own: (status: string) => ["licence-register", "own", status] as const, parties: (filter: Record<string, string | undefined>, page: number) => ["licence-register", "parties", filter, page] as const },
  branchClone: { all: ["branch-clone"] as const, options: ["branch-clone", "options"] as const, preview: (s: string, t: string) => ["branch-clone", "preview", s, t] as const, history: (page: number) => ["branch-clone", "history", page] as const },
  customFields: { all: ["custom-fields"] as const, list: (target: string | undefined) => ["custom-fields", "list", target] as const, options: ["custom-fields", "options"] as const, values: (target: string, recordId: string) => ["custom-fields", "values", target, recordId] as const },
  centralControl: { all: ["central-control"] as const, status: ["central-control", "status"] as const, pushes: (entity: string | undefined, branchId: string | undefined, page: number) => ["central-control", "pushes", entity, branchId, page] as const, overrides: (branchId: string | undefined, entity: string | undefined) => ["central-control", "overrides", branchId, entity] as const, records: (entity: string, q: string) => ["central-control", "records", entity, q] as const },
  assistant: { all: ["assistant"] as const, home: ["assistant", "home"] as const, conversation: (id: string) => ["assistant", "conversation", id] as const, settings: ["assistant", "settings"] as const, items: ["assistant", "items"] as const, documents: ["assistant", "documents"] as const, documentSearch: (q: string) => ["assistant", "documents", "search", q] as const },
  hospital: {
    all: ["hospital"] as const,
    admissions: (status: string, q: string, page: number) => ["hospital", "admissions", status, q, page] as const,
    admission: (id: string) => ["hospital", "admission", id] as const,
    payers: ["hospital", "payers"] as const,
    claims: ["hospital", "claims"] as const,
    prescriptions: (status: string, page: number) => ["hospital", "prescriptions", status, page] as const,
  },
  gsp: ["gstProvider"] as const,
  online: {
    all: ["online"] as const,
    orders: (status: string, page: number) => ["online", "orders", status, page] as const,
    order: (id: string) => ["online", "order", id] as const,
    channels: ["online", "channels"] as const,
    listings: (code: string) => ["online", "listings", code] as const,
  },
  shop: {
    info: (key: string) => ["shop", key] as const,
    items: (key: string, q: string) => ["shop", key, "items", q] as const,
    order: (key: string, ref: string) => ["shop", key, "order", ref] as const,
  },
  sso: { settings: ["sso", "settings"] as const, roles: ["sso", "roles"] as const },
  dataResidency: { all: ["data-residency"] as const, status: ["data-residency", "status"] as const, certificate: (id: string) => ["data-residency", "certificate", id] as const },
  securityPolicy: { all: ["security-policy"] as const, policy: ["security-policy", "policy"] as const, protection: ["security-policy", "protection"] as const },
  fraudAlerts: { all: ["fraud-alerts"] as const, list: (filter: Record<string, string | undefined>, page: number) => ["fraud-alerts", "list", filter, page] as const, one: (id: string) => ["fraud-alerts", "one", id] as const, rules: ["fraud-alerts", "rules"] as const },
  securityCentre: { all: ["security-centre"] as const, centre: ["security-centre", "centre"] as const, passkeys: ["security-centre", "passkeys"] as const, events: (page: number) => ["security-centre", "events", page] as const },
  ownerDigest: { all: ["owner-digest"] as const, settings: ["owner-digest", "settings"] as const, preview: ["owner-digest", "preview"] as const, runs: (page: number) => ["owner-digest", "runs", page] as const },
  whatsappUsage: { all: ["whatsapp-usage"] as const, summary: (month: string) => ["whatsapp-usage", "summary", month] as const, templates: ["whatsapp-usage", "templates"] as const, library: ["whatsapp-usage", "library"] as const, rates: ["whatsapp-usage", "rates"] as const, messages: (month: string, status: string, page: number) => ["whatsapp-usage", "messages", month, status, page] as const },
  printDesign: { all: ["print-design"] as const, options: ["print-design", "options"] as const, one: (docType: string) => ["print-design", "one", docType] as const, logo: (docType: string, version: number) => ["print-design", "logo", docType, version] as const },
  accountantAccess: { all: ["accountant-access"] as const, options: ["accountant-access", "options"] as const, list: (page: number) => ["accountant-access", "list", page] as const, views: (id: string, page: number) => ["accountant-access", "views", id, page] as const },
  exportCentre: { all: ["export-centre"] as const, options: ["export-centre", "options"] as const, fields: ["export-centre", "fields"] as const, schedules: ["export-centre", "schedules"] as const, jobs: (filter: Record<string, string | undefined>, page: number) => ["export-centre", "jobs", filter, page] as const },
  stockRequests: { all: ["stock-requests"] as const, options: ["stock-requests", "options"] as const, list: (filter: Record<string, string | undefined>, page: number) => ["stock-requests", "list", filter, page] as const },
  sms: { all: ["sms"] as const },
  incomeTax: { all: ["income-tax"] as const, one: (pan: string | undefined, taxYear: number | undefined) => ["income-tax", pan, taxYear] as const },
  finalAccounts: { all: ["final-accounts"] as const, one: (from: string, to: string) => ["final-accounts", from, to] as const },
  customerSales: { all: ["customer-sales"] as const, list: (filter: Record<string, string | undefined>, page: number) => ["customer-sales", filter, page] as const },
  manufacturerReport: { all: ["manufacturer-report"] as const, list: (filter: Record<string, string | undefined>, page: number) => ["manufacturer-report", filter, page] as const },
  staffPerformance: { all: ["staff-performance"] as const, list: (by: string, filter: Record<string, string | undefined>, page: number) => ["staff-performance", by, filter, page] as const, counters: (filter: Record<string, string | undefined>, page: number) => ["staff-performance", "counters", filter, page] as const },
  salesPerformance: { all: ["sales-performance"] as const, list: (view: string, filter: Record<string, string | undefined>, page: number) => ["sales-performance", view, filter, page] as const },
  intelligence: {
    all: ["intelligence"] as const,
    list: (tab: string, filter: Record<string, string | undefined>, page: number) => ["intelligence", tab, filter, page] as const,
    one: (kind: string, id: string, branch?: string) => ["intelligence", kind, id, branch] as const,
  },
  salesmanReport: { all: ["salesman-report"] as const, list: (filter: Record<string, string | undefined>, page: number) => ["salesman-report", filter, page] as const },
  destruction: { all: ["destruction"] as const, options: ["destruction", "options"] as const, candidates: (q: string) => ["destruction", "candidates", q] as const, list: (filter: Record<string, string | undefined>, page: number) => ["destruction", "list", filter, page] as const, one: (id: string) => ["destruction", "one", id] as const },
  yearClosing: { all: ["year-closing"] as const, years: ["year-closing", "years"] as const, one: (id: string) => ["year-closing", "one", id] as const },
  periodLocks: { all: ["period-locks"] as const, list: (company: string, status: string) => ["period-locks", company, status] as const },
  rateNotes: {
    all: ["rate-notes"] as const,
    options: ["rate-notes", "options"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["rate-notes", "list", filter, page] as const,
    one: (side: string, id: string) => ["rate-notes", "one", side, id] as const,
    invoices: (side: string, q: string) => ["rate-notes", "invoices", side, q] as const,
  },
  onlinePayments: {
    all: ["online-payments"] as const,
    list: (filter: unknown, page: number) => ["online-payments", "list", filter, page] as const,
    one: (id: string) => ["online-payments", "one", id] as const,
  },
  cheques: {
    all: ["cheques"] as const,
    options: ["cheques", "options"] as const,
    formats: ["cheques", "formats"] as const,
    books: (status: string) => ["cheques", "books", status] as const,
    book: (id: string) => ["cheques", "book", id] as const,
    register: (filter: Record<string, string | undefined>, page: number) => ["cheques", "register", filter, page] as const,
    print: (id: string) => ["cheques", "print", id] as const,
  },
  // financial dashboard (reporting /api/v1/dashboard/finance, DSH-05)
  financeDashboard: ["finance-dashboard"] as const,
  homeDashboard: ["home-dashboard"] as const,
  homeOverview: (branchId: string, period: string) => ["home-overview", branchId, period] as const,
  partyRegistrations: {
    all: ["party-registrations"] as const,
    options: ["party-registrations", "options"] as const,
    list: (status: string, q: string, page: number) => ["party-registrations", "list", status, q, page] as const,
    detail: (id: string) => ["party-registrations", "detail", id] as const,
    publicForm: (token: string) => ["party-registrations", "public", token] as const,
  },
  approvals: {
    all: ["approvals"] as const,
    options: ["approvals", "options"] as const,
    list: (type: string, status: string, q: string, page: number) => ["approvals", "list", type, status, q, page] as const,
    detail: (id: string) => ["approvals", "detail", id] as const,
  },
  transfers: {
    all: ["transfers"] as const,
    options: ["transfers", "options"] as const,
    list: (status: string, from: string, to: string, page: number) => ["transfers", "list", status, from, to, page] as const,
    detail: (id: string) => ["transfers", "detail", id] as const,
    invoice: (id: string) => ["transfers", "invoice", id] as const,
  },
  reallocation: {
    list: (from: string, reason: string) => ["reallocation", from, reason] as const,
  },
  ewayBills: {
    all: ["eway-bills"] as const,
    options: ["eway-bills", "options"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["eway-bills", "list", filter, page] as const,
    readiness: (invoiceId: string) => ["eway-bills", "readiness", invoiceId] as const,
  },
  eInvoices: {
    all: ["e-invoices"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["e-invoices", "list", filter, page] as const,
  },
  distributorPricing: {
    all: ["distributor-pricing"] as const,
    rules: (filter: Record<string, string | undefined>, page: number) => ["distributor-pricing", "rules", filter, page] as const,
    discounts: (filter: Record<string, string | undefined>, page: number) => ["distributor-pricing", "discounts", filter, page] as const,
    check: (customerId: string, itemId: string) => ["distributor-pricing", "check", customerId, itemId] as const,
  },
  wholesaleInvoice: {
    all: ["wholesale-invoice"] as const,
    options: ["wholesale-invoice", "options"] as const,
    detail: (id: string) => ["wholesale-invoice", "detail", id] as const,
  },
  cashShifts: {
    all: ["cash-shifts"] as const,
    options: ["cash-shifts", "options"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["cash-shifts", "list", filter, page] as const,
    current: (branchId: string) => ["cash-shifts", "current", branchId] as const,
    detail: (id: string) => ["cash-shifts", "detail", id] as const,
    transactions: (id: string, page: number) => ["cash-shifts", "transactions", id, page] as const,
  },
  quotations: {
    all: ["quotations"] as const,
    options: ["quotations", "options"] as const,
    quote: (body: unknown) => ["quotations", "quote", body] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["quotations", "list", filter, page] as const,
    detail: (id: string) => ["quotations", "detail", id] as const,
  },
  reservations: {
    all: ["stock-reservations"] as const,
    options: ["stock-reservations", "options"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["stock-reservations", "list", filter, page] as const,
    availability: (filter: Record<string, string | undefined>, page: number) => ["stock-reservations", "availability", filter, page] as const,
    availabilityOf: (branchId: string, itemId: string) => ["stock-reservations", "availability-of", branchId, itemId] as const,
  },
  counts: {
    all: ["stock-counts"] as const,
    barcode: (code: string) => ["stock-counts", "barcode", code] as const,
    options: ["stock-counts", "options"] as const,
    list: (status: string, branch: string, page: number) => ["stock-counts", "list", status, branch, page] as const,
    detail: (id: string) => ["stock-counts", "detail", id] as const,
  },
  stockJournals: {
    all: ["stock-journals"] as const,
    options: ["stock-journals", "options"] as const,
    list: (q: string, page: number) => ["stock-journals", "list", q, page] as const,
    detail: (id: string) => ["stock-journals", "detail", id] as const,
  },
  vouchers: {
    all: ["stock-vouchers"] as const,
    options: ["stock-vouchers", "options"] as const,
    list: (direction: string, status: string, q: string, page: number) => ["stock-vouchers", "list", direction, status, q, page] as const,
    detail: (id: string) => ["stock-vouchers", "detail", id] as const,
  },
  indents: {
    all: ["indents"] as const,
    options: ["indents", "options"] as const,
    list: (status: string, branchId: string, q: string, page: number) => ["indents", "list", status, branchId, q, page] as const,
    outlets: ["indents", "outlets"] as const,
    detail: (id: string) => ["indents", "detail", id] as const,
    suggestions: (branchId: string) => ["indents", "suggestions", branchId] as const,
    consolidation: (warehouse: string) => ["indents", "consolidation", warehouse] as const,
  },
  search: (q: string) => ["command-search", q] as const,
  branchDashboard: (from: string, to: string) => ["dashboard", "branches", from, to] as const,
  // wholesale dashboard (sales /api/v1/dashboard/wholesale, DSH-03)
  wholesaleDashboard: ["wholesale-dashboard"] as const,

  // retail dashboard (sales /api/v1/dashboard/retail, DSH-02) — Nitheesh
  pos: {
    all: ["pos"] as const,
    options: ["pos", "options"] as const,
    items: (branchId: string, q: string) => ["pos", "items", branchId, q] as const,
    quote: (bill: unknown, approvalKey?: string) => ["pos", "quote", bill, approvalKey ?? null] as const,
    saleCheck: (customerId: string) => ["pos", "sale-check", customerId] as const,
    substitutes: (branchId: string, itemId: string) => ["pos", "substitutes", branchId, itemId] as const,
    lastRates: (customerId: string, itemIds: string[]) => ["pos", "last-rates", customerId, itemIds] as const,
    doctors: (q: string) => ["pos", "doctors", q] as const,
    safety: (customerId: string, itemIds: string[]) => ["pos", "safety", customerId, itemIds] as const,
    conversions: (request: unknown) => ["pos", "conversions", request] as const,
    unknownBarcode: (code: string) => ["pos", "unknown-barcode", code] as const,
    repeatWalkIns: ["pos", "repeat-walk-ins"] as const,
    services: (active: boolean) => ["pos", "services", active] as const,
    gateway: ["integrations", "counter-gateway"] as const,
    payment: (id: string) => ["pos", "payment", id] as const,
  },
  sales: {
    all: ["sales"] as const,
    dashboard: ["sales", "dashboard"] as const,
    // sales invoice list (sales /api/v1/sales/invoices, POS-20)
    invoices: (filter: Record<string, string | undefined>, page: number) => ["sales", "invoices", filter, page] as const,
    invoice: (id: string) => ["sales", "invoice", id] as const,
    invoiceDraft: (id: string) => ["sales", "invoice-draft", id] as const,
    // not under "sales": a saved invoice must not re-ask what an open form comes to
    invoiceQuote: (body: unknown) => ["sales-invoice-quote", body] as const,
    printOptions: ["sales", "print-options"] as const,
    // bill reprint (POS-10 / POS-25 / POS-27) and the public QR page
    printView: (id: string) => ["sales", "print", id] as const,
    verification: (token: string) => ["sales", "verification", token] as const,
    // sales returns history (returns /api/v1/sales-returns, RET-01)
    returns: (filter: Record<string, string | undefined>, page: number) => ["sales", "returns", filter, page] as const,
    returnDetail: (id: string) => ["sales", "returns", "detail", id] as const,
    returnOptions: ["sales", "returns", "options"] as const,
    // new sales return: posted invoices that can still be returned against (RET-01)
    noBillGoods: (branchId: string, q: string) => ["sales", "returns", "no-bill", branchId, q] as const,
    returnableInvoices: (q: string, branchId: string) => ["sales", "returns", "returnable", q, branchId] as const,
    returnableInvoice: (id: string) => ["sales", "returns", "returnable", "invoice", id] as const,
    // sales credit notes (returns /api/v1/sales-credit-notes, RET-02)
    creditNotes: (filter: Record<string, string | undefined>, page: number) => ["sales", "credit-notes", filter, page] as const,
    creditNoteDetail: (id: string) => ["sales", "credit-notes", "detail", id] as const,
    creditNotePrint: (id: string) => ["sales", "credit-notes", "print", id] as const,
    creditNoteOptions: ["sales", "credit-notes", "options"] as const,
    // document masters (sales /api/v1/document-masters/{kind}, DOC-04) — Nitheesh
    masters: ["sales", "document-masters"] as const,
    masterList: (kind: string, filter: Record<string, string | boolean | undefined>, page: number) => ["sales", "document-masters", kind, filter, page] as const,
  },

  // supplier price list (purchase /api/v1/suppliers/{id}/prices, PTY-11) — Nitheesh
  // the keys a person changed (identity /api/v1/me/shortcuts, MKT-08)
  shortcuts: ["shortcuts"] as const,
  // the language a person sees Marunthagam in (tenancy /api/v1/me/language, PLT-18)
  myLanguage: ["my-language"] as const,
  // the counter PIN and who can be switched to (PLT-10)
  counterPin: ["counter-pin"] as const,
  counterPeople: ["counter-pin", "people"] as const,
  myEdition: ["my-edition"] as const,
  purchase: {
    // purchase invoice entry (/purchase/invoices/new)
    all: ["purchase"] as const,
    // emailed supplier bills (/purchase/inbox)
    inbox: ["purchase", "inbox"] as const,
    inboxBills: (status: string | undefined, page: number) => ["purchase", "inbox", "bills", status ?? "", page] as const,
    inboxBill: (id: string) => ["purchase", "inbox", "bill", id] as const,
    entry: (id: string) => ["purchase", "entry", id] as const,
    medicineSearch: (q: string) => ["purchase", "medicine-search", q] as const,
    attachments: (invoiceId: string) => ["purchase", "attachments", invoiceId] as const,
    contracts: (supplierId: string) => ["purchase", "rate-contracts", supplierId] as const,
    // reorder management (/inventory/reorder, PUR-11, MKT-01)
    reorderAll: ["purchase", "reorder"] as const,
    reorder: (branchId: string) => ["purchase", "reorder", branchId] as const,
    shortBookAll: ["purchase", "short-book"] as const,
    shortBook: (branchId: string) => ["purchase", "short-book", branchId] as const,
    // purchase import mapping wizard (/purchase/import, PUR-04)
    importMapping: (supplierId: string) => ["purchase", "import-mapping", supplierId] as const,
    dashboard: ["purchase", "dashboard"] as const,
    supplierPricesAll: (supplierId: string) => ["purchase", "supplier-prices", supplierId] as const,
    supplierPrices: (supplierId: string, filter: Record<string, string | undefined>, page: number) => ["purchase", "supplier-prices", supplierId, filter, page] as const,
    // purchase orders (purchase /api/v1/purchase-orders, PUR-01) — Meyyarivu
    ordersAll: ["purchase", "orders"] as const,
    orders: (filter: Record<string, string | undefined>, page: number) => ["purchase", "orders", "list", filter, page] as const,
    order: (id: string) => ["purchase", "orders", "one", id] as const,
    orderEmails: (id: string) => ["purchase", "orders", "one", id, "emails"] as const,
    orderOptions: ["purchase", "orders", "options"] as const,
    priceLookup: (supplierId: string) => ["purchase", "orders", "price-lookup", supplierId] as const,
    // purchase returns, the history (returns /api/v1/purchase-returns, RET-03)
    returns: (filter: Record<string, string | undefined>, page: number) => ["purchase", "returns", "list", filter, page] as const,
    return: (id: string) => ["purchase", "returns", "one", id] as const,
    returnOptions: ["purchase", "returns", "options"] as const,
    // supplier debit notes (returns /api/v1/purchase-debit-notes, RET-03)
    debitNotes: (filter: Record<string, string | undefined>, page: number) => ["purchase", "debit-notes", "list", filter, page] as const,
    debitNote: (id: string) => ["purchase", "debit-notes", "one", id] as const,
    debitNoteOptions: ["purchase", "debit-notes", "options"] as const,
    // purchase invoices (purchase /api/v1/purchase-invoices, PUR-02) — Meyyarivu
    invoices: (filter: Record<string, string | undefined>, page: number) => ["purchase", "invoices", "list", filter, page] as const,
    // purchase price analysis (PUR-09, PUR-15)
    priceAnalysisItems: (filter: Record<string, string | undefined>, page: number) => ["purchase", "price-analysis", "items", filter, page] as const,
    priceAnalysisDetail: (itemId: string, filter: Record<string, string | undefined>, page: number) => ["purchase", "price-analysis", "detail", itemId, filter, page] as const,
  },

  // sales orders (sales /api/v1/sales-orders, WHS-01)
  salesOrders: {
    all: ["sales-orders"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["sales-orders", "list", filter, page] as const,
    one: (id: string) => ["sales-orders", "one", id] as const,
    options: ["sales-orders", "options"] as const,
    sources: ["sales-orders", "sources"] as const,
    pending: (filter: Record<string, string | undefined>, page: number) => ["sales-orders", "pending", filter, page] as const,
    pickList: (id: string) => ["sales-orders", "pick-list", id] as const,
    terms: (customerId: string) => ["sales-orders", "terms", customerId] as const,
  },

  // dispatch checking (sales /api/v1/dispatch-checks, WHS-19)
  dispatchChecks: {
    all: ["dispatch-checks"] as const,
    byChallan: (challanId: string) => ["dispatch-checks", "by-challan", challanId] as const,
  },
  // GRN check-in (purchase /api/v1/grn-checks, WHS-19)
  grnChecks: {
    all: ["grn-checks"] as const,
    byReceipt: (receiptId: string) => ["grn-checks", "by-receipt", receiptId] as const,
  },
  // stock and sales statement (inventory /api/v1/stock-statements, WHS-17)
  stockStatement: {
    all: ["stock-statement"] as const,
    page: (filter: Record<string, string | undefined>, page: number) => ["stock-statement", "page", filter, page] as const,
  },
  // collection tagging (payment /api/v1/collection-sheets, WHS-21)
  replacements: {
    all: ["replacements"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["replacements", "list", filter, page] as const,
    one: (id: string) => ["replacements", "one", id] as const,
    options: ["replacements", "options"] as const,
    returnLines: (customerId: string) => ["replacements", "return-lines", customerId] as const,
    invoices: (id: string) => ["replacements", "invoices", id] as const,
  },
  collections: {
    all: ["collection-sheets"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["collection-sheets", "list", filter, page] as const,
    one: (id: string) => ["collection-sheets", "one", id] as const,
    options: ["collection-sheets", "options"] as const,
    openInvoices: (customerId: string) => ["collection-sheets", "open-invoices", customerId] as const,
    report: (filter: Record<string, string | undefined>) => ["collection-sheets", "report", filter] as const,
  },
  // delivery challans and dispatch (sales /api/v1/delivery-challans, DOC-01, WHS-05)
  challans: {
    all: ["delivery-challans"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["delivery-challans", "list", filter, page] as const,
    one: (id: string) => ["delivery-challans", "one", id] as const,
    options: ["delivery-challans", "options"] as const,
    pending: (orderId: string) => ["delivery-challans", "pending", orderId] as const,
    tracking: (filter: Record<string, string | boolean | undefined>, page: number) => ["delivery-challans", "tracking", filter, page] as const,
    parcels: (id: string) => ["delivery-challans", "parcels", id] as const,
    invoicePlan: (id: string, challanIds: string[]) => ["delivery-challans", "invoice-plan", id, challanIds] as const,
    pod: (filter: Record<string, string | undefined>, page: number) => ["delivery-challans", "pod", filter, page] as const,
  },

  // activity timeline (audit /api/v1/activity, DSH-07) — Nitheesh
  activity: {
    all: ["activity"] as const,
    options: ["activity", "options"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["activity", "list", filter, page] as const,
  },
  // audit report (audit /api/v1/audit-events, PLT-12) — Nitheesh
  audit: {
    all: ["audit"] as const,
    options: ["audit", "options"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["audit", "list", filter, page] as const,
    integrity: ["audit", "integrity"] as const,
    streams: ["audit", "streams"] as const,
  },

  // import centre (imports /api/v1/imports, PLT-16 / ADM-06) — Nitheesh
  imports: {
    all: ["imports"] as const,
    templates: ["imports", "templates"] as const,
    types: ["imports", "types"] as const,
    sources: ["imports", "sources"] as const,
    openingCheck: ["imports", "opening-check"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["imports", "list", filter, page] as const,
    job: (id: string) => ["imports", "job", id] as const,
    // the job's status is part of the key: rows are re-read when a check or an import finishes
    rows: (id: string, jobStatus: string, rowStatus: string, page: number) => ["imports", "rows", id, jobStatus, rowStatus, page] as const,
  },

  // platform (Marunthagam staff, ADR-0020): reference data PLT-22 — Nitheesh
  platform: {
    plans: ["platform", "plans"] as const,
    emailTemplates: ["platform", "email-templates"] as const,
    emailPreview: (code: string, draft: unknown, layoutVersion: number) => ["platform", "email-preview", code, draft, layoutVersion] as const,
    licensesAll: ["platform", "licenses"] as const,
    licenses: (filter: Record<string, string | undefined>, page: number) => ["platform", "licenses", filter, page] as const,
    licenseAll: ["platform", "license"] as const,
    billingProfile: ["platform", "billing-profile"] as const,
    licenseInvoices: (id: string) => ["platform", "license", id, "invoices"] as const,
    license: (id: string) => ["platform", "license", id] as const,
    dashboard: ["platform", "dashboard"] as const,
    analytics: ["platform", "analytics"] as const,
    support: (tenantId: string) => ["platform", "support", tenantId] as const,
    subscription: (tenantId: string) => ["platform", "subscription", tenantId] as const,
    businesses: (q: string, status: string, page: number) => ["platform", "businesses", q, status, page] as const,
    onboardingAll: ["platform", "onboarding"] as const,
    onboardingOverview: (days: number | undefined) => ["platform", "onboarding", "overview", days] as const,
    onboardingBusinesses: (filter: Record<string, string | boolean | undefined>, page: number) => ["platform", "onboarding", "businesses", filter, page] as const,
    onboardingCalls: (done: boolean, page: number) => ["platform", "onboarding", "calls", done, page] as const,
    onboardingNudges: (id: string) => ["platform", "onboarding", "nudges", id] as const,
    datasets: ["platform", "reference-data"] as const,
    loads: (code: string) => ["platform", "reference-data", code, "loads"] as const,
    // feature flags, channels, desktop releases PLT-39
    releaseOptions: ["platform", "releases", "options"] as const,
    flags: ["platform", "releases", "flags"] as const,
    overrides: (code: string) => ["platform", "releases", "flags", code, "tenants"] as const,
    tenants: (q: string) => ["platform", "releases", "tenants", q] as const,
    desktopReleases: ["platform", "releases", "desktop"] as const,
    changes: ["platform", "releases", "changes"] as const,
    // security assurance PLT-44, SEC-07
    security: ["platform", "security"] as const,
    securityOptions: ["platform", "security", "options"] as const,
    disclosureCredits: ["platform", "security", "disclosure-credits"] as const,
    statusNotices: ["platform", "status", "notices"] as const,
    securityOverview: ["platform", "security", "overview"] as const,
    findings: (f: Record<string, string>) => ["platform", "security", "findings", f] as const,
    incidents: (status: string) => ["platform", "security", "incidents", status] as const,
    securityReviews: ["platform", "security", "reviews"] as const,
    securityReview: (id: string) => ["platform", "security", "reviews", id] as const,
    certifications: ["platform", "security", "certifications"] as const,
    controls: ["platform", "security", "controls"] as const,
    detectionRules: ["platform", "security", "rules"] as const,
    securityAlerts: (status: string) => ["platform", "security", "alerts", status] as const,
    keyInventory: ["platform", "keys"] as const,
    reliability: ["platform", "reliability"] as const,
    // privileged access SEC-06
    privileged: ["platform", "privileged"] as const,
    privilegedOptions: ["platform", "privileged", "options"] as const,
    privilegedOverview: ["platform", "privileged", "overview"] as const,
    privilegedStaff: ["platform", "privileged", "staff"] as const,
    privilegedElevations: (status: string) => ["platform", "privileged", "elevations", status] as const,
    privilegedApprovals: (status: string) => ["platform", "privileged", "approvals", status] as const,
    privilegedKeys: ["platform", "privileged", "keys"] as const,
    myKeys: ["platform", "privileged", "my-keys"] as const,
    breakGlassEvents: ["platform", "privileged", "break-glass-events"] as const,
  },

  // goods received notes (purchase /api/v1/goods-receipts, PUR-03) — Meyyarivu
  goodsReceipts: {
    all: ["goods-receipts"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["goods-receipts", "list", filter, page] as const,
    one: (id: string) => ["goods-receipts", "one", id] as const,
    options: ["goods-receipts", "options"] as const,
    // pending purchase order lines (PUR-19): under this prefix so a saved or cancelled note reloads them
    pendingLines: (filter: { supplierId?: string; q?: string; orderId?: string[] }, page: number, size: number) => ["goods-receipts", "pending-lines", filter, page, size] as const,
  },
  // suspended / held bills (sales /api/v1/sales/held-bills, POS-09)
  heldBills: {
    all: ["held-bills"] as const,
    list: (filter: Record<string, string | boolean | undefined>, page: number) => ["held-bills", "list", filter, page] as const,
    one: (id: string) => ["held-bills", "one", id] as const,
  },
  // supplier claims (returns /api/v1/supplier-claims, RET-04)
  supplierClaims: {
    all: ["supplier-claims"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["supplier-claims", "list", filter, page] as const,
    one: (id: string) => ["supplier-claims", "one", id] as const,
    options: ["supplier-claims", "options"] as const,
  },
  // customer claims (returns /api/v1/customer-claims, WHS-13)
  customerClaims: {
    all: ["customer-claims"] as const,
    list: (filter: Record<string, string | undefined>, page: number) => ["customer-claims", "list", filter, page] as const,
    one: (id: string) => ["customer-claims", "one", id] as const,
    options: ["customer-claims", "options"] as const,
  },
  // sales targets (sales /api/v1/sales-targets, WHS-22)
  subStockists: {
    all: ["sub-stockists"] as const,
    list: (filter: object, page: number) => ["sub-stockists", "list", filter, page] as const,
    part: (id: string, part: string, extra?: unknown) => ["sub-stockists", id, part, extra] as const,
  },
  salesTargets: {
    all: ["sales-targets"] as const,
    list: (filter: object, page: number) => ["sales-targets", "list", filter, page] as const,
    leaderboard: (from?: string, to?: string) => ["sales-targets", "leaderboard", from, to] as const,
    options: ["sales-targets", "options"] as const,
  },
  // online ordering (trade /api/v1/trade-connections and /api/v1/distributor-orders, MKT-03)
  trade: {
    all: ["trade"] as const,
    connections: ["trade", "connections"] as const,
    ordersAll: ["trade", "orders"] as const,
    orders: (status: string | undefined, page: number) => ["trade", "orders", "list", status, page] as const,
    order: (id: string) => ["trade", "orders", "one", id] as const,
    items: (connectionId: string, q: string) => ["trade", "items", connectionId, q] as const,
    quote: (connectionId: string, lines: { distributorItemId: string; qty: string }[]) => ["trade", "quote", connectionId, lines] as const,
    quotesAll: ["trade", "quote"] as const,
    // distributor marketplace (/purchase/marketplace, PUR-18)
    marketAll: ["trade", "market"] as const,
    market: (q: string) => ["trade", "market", "items", q] as const,
    marketCompare: (lines: { itemId: string; qty: string; offerKeys: string[] }[]) => ["trade", "market", "compare", lines] as const,
    offerLists: ["trade", "market", "lists"] as const,
    offerLines: (supplierId: string, unmatched: boolean, page: number) => ["trade", "market", "lines", supplierId, unmatched, page] as const,
    portal: ["trade", "portal-accesses"] as const,
  },

  // field sales (/wholesale/salesman-orders, MOB-02). `online` is in the reading keys, so a new connection reads again
  fieldSales: {
    all: ["fieldSales"] as const,
    me: (user: string | undefined, online: boolean) => ["fieldSales", "me", user, online] as const,
    day: (user: string | undefined, online: boolean) => ["fieldSales", "day", user, online] as const,
    sheet: (user: string | undefined, online: boolean, customerId: string, branchId: string | undefined) => ["fieldSales", "sheet", user, online, customerId, branchId] as const,
    savedAll: ["fieldSales", "saved"] as const,
    saved: (user: string | undefined) => ["fieldSales", "saved", user] as const,
    items: (customerId: string, branchId: string | undefined, q: string) => ["fieldSales", "items", customerId, branchId, q] as const,
    quote: (customerId: string, branchId: string | undefined, lines: { itemId: string; qty: string }[]) => ["fieldSales", "quote", customerId, branchId, lines] as const,
    waitingAll: ["fieldSales", "waiting"] as const,
    waiting: (user: string | undefined) => ["fieldSales", "waiting", user] as const,
    visits: (filter: Record<string, string | boolean | undefined>, page: number) => ["fieldSales", "visits", filter, page] as const,
    visit: (id: string) => ["fieldSales", "visit", id] as const,
    team: (date: string) => ["fieldSales", "team", date] as const,
    logins: ["fieldSales", "logins"] as const,
  },

  // retailer portal, the retailer's own side (/portal, WHS-10): never mixed with a Marunthagam sign-in's data
  portal: {
    all: ["portal"] as const,
    me: ["portal", "me"] as const,
    link: (token: string) => ["portal", "link", token] as const,
    items: (q: string) => ["portal", "items", q] as const,
    quote: (lines: { itemId: string; qty: string }[]) => ["portal", "quote", lines] as const,
    orders: ["portal", "orders"] as const,
    orderList: (page: number) => ["portal", "orders", "list", page] as const,
    order: (id: string) => ["portal", "orders", "one", id] as const,
    outstanding: ["portal", "outstanding"] as const,
  },
  training: {
    all: ["training"] as const,
    mine: ["training", "mine"] as const,
    staff: (q: string, page: number) => ["training", "staff", q, page] as const,
  },
  developer: {
    all: ["developer"] as const,
    apiKeys: ["developer", "api-keys"] as const,
    webhooks: ["developer", "webhooks"] as const,
    publicApi: ["developer", "public-api"] as const,
    allMessages: (webhookId: string, event: string, status: string, page: number) => ["developer", "webhooks", "all", webhookId, event, status, page] as const,
    webhookMessages: (id: string, status: string, page: number) => ["developer", "webhooks", id, status, page] as const,
  },
};
