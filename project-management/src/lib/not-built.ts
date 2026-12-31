/**
 * Hub → Not built yet. The gaps below were checked by hand against the code on develop (audit of 24-12-2026,
 * docs/planning/AUDIT_2026-12-24.md). The on-screen notices are scanned by scripts/scan-not-built.mjs. A gap is not
 * deleted when it is built: merging a PR with a "Gaps: <id>" line moves it to Done on the page (lib/gap-state.ts).
 */

export type GapKind = "build" | "connect" | "stale" | "external";

export type Gap = {
  id: string;
  kind: GapKind;
  area: string;
  title: string;
  /** Screens where the gap shows. */
  routes: string[];
  /** What the code says today, so the developer can check before starting. */
  evidence: string;
  /** What "done" means. */
  todo: string;
};

export const KINDS: { key: GapKind; label: string; help: string }[] = [
  { key: "build", label: "Not built", help: "No working code yet: needs database, API and screen." },
  { key: "connect", label: "Half built", help: "Part of it exists. The rest, usually the screen wiring, is missing." },
  { key: "stale", label: "Wrong message", help: "The feature exists, but a screen or API still says it is not built." },
  { key: "external", label: "Needs outside help", help: "Waits for a provider account, a confirmed rule or a later phase." },
];

const g = (kind: GapKind, id: string, area: string, title: string, routes: string[], evidence: string, todo: string): Gap => ({ id, kind, area, title, routes, evidence, todo });

export const GAPS: Gap[] = [
  g("build", "creditnote-print", "Sales", "Print a sales credit note", ["/sales/credit-notes"], "SalesCreditNoteService PRINT action is unavailable; no print endpoint.", "Printable credit note through the existing print designs, with a print log and a Print button."),
  g("build", "return-exchange", "Sales", "Exchange on a sales return", ["/sales/returns", "/sales/returns/new"], "SalesReturnService EXCHANGE is unavailable.", "Return lines and new sale lines in one flow, settling only the difference. Returned stock and new stock move in one transaction."),
  g("build", "po-send", "Purchase", "Send a purchase order by email", ["/purchase/orders", "/purchase/orders/new"], "WhatsApp is wired (the shop's own WhatsApp, from an issued order). There is no email and no send log.", "Send an issued order through the existing email sender, with a send log and a clear error when no channel is connected."),
  g("build", "so-edit", "Wholesale", "Edit a draft sales order", ["/sales/orders", "/sales/orders/new"], "/api/v1/sales-orders/{id} has no PUT.", "PUT for draft orders only, re-pricing on the server, If-Match, audit; edit screen."),
  g("build", "grn-edit", "Purchase", "Edit a saved goods received note", ["/purchase/grn"], "Goods receipts have create and cancel only.", "Decide from the stock-ledger rules what may change before posting. Never edit posted stock; correct by cancel and re-create."),
  g("build", "challan-invoice", "Wholesale", "Raise an invoice from a delivery challan", ["/sales/challans"], "Invoices are raised from a sales order only (/sales-orders/{id}/invoice).", "Invoice exactly the dispatched quantities of one or more challans, never billing a quantity twice."),
  g("build", "transfer-invoice", "Inventory", "Tax invoice for a transfer between two GSTINs", ["/inventory/transfers"], "StockTransferService sets taxInvoiceNeeded but raises nothing.", "GST tax invoice for the transfer with its own number series and tax from configuration, linked to the challan."),
  g("build", "composition", "GST", "Composition scheme billing (GST-07)", ["/gst/settings"], "Counter bills charge GST even when the company is registered as Composition.", "Bill of supply with no tax charged for Composition companies, confirmed wording, shared test vectors for Java and billing-engine."),
  g("build", "rack-assign", "Inventory", "Put medicines on racks", ["/inventory/racks"], "Racks are a list only; no medicine carries a rack.", "Rack per medicine per branch, set from the item and in bulk, shown on search, pick list and stock."),
  g("build", "mrp-revision", "Inventory", "MRP revision and price history (INV-19)", ["/masters/items/history", "/inventory/batches/detail"], "No MRP revision or price history code.", "Effective-dated MRP revision with the old-stock rule researched and recorded, and a price history on the medicine."),
  g("build", "valuation-methods", "Inventory", "FIFO and weighted average stock valuation", ["/inventory/valuation"], "ValuationService values at landed cost only.", "Method chosen in tenant settings, calculated from the movement ledger, with test vectors."),
  g("build", "damaged-bucket", "Inventory", "Separate damaged-stock bucket", ["/inventory/damaged", "/purchase/returns/new"], "Damaged stock is still counted in the batch balance.", "A damaged stock state moved by ledger rows only, excluded from sellable stock, used by returns and write-off."),
  g("build", "discontinued-block", "Masters", "Block buying discontinued medicines", ["/masters/items/discontinued"], "Only sales orders refuse a discontinued medicine; purchase orders do not. The returns-allowed setting is missing.", "Refuse in purchase orders and purchases, decide the counter rule as a setting, add 'returns allowed'."),
  g("build", "bulk-fields", "Masters", "More fields in bulk update", ["/masters/items"], "Rack, category, discount cap, reorder level, price list and salesman cannot be bulk changed.", "Add each field that now has a master (check first), through the existing preview and approval flow."),
  g("build", "xlsx-export", "Masters", "Excel (.xlsx) export of medicines", ["/masters/items/export"], "CSV only.", "Real .xlsx output from the API beside CSV. Justify any new library in the PR."),
  g("build", "qr-labels", "Masters", "QR and thermal-printer labels", ["/masters/items", "/inventory/batches"], "Label printing is browser only; no QR.", "QR option on labels and direct thermal printing through the desktop ESC/POS code."),
  g("build", "rx-unlink", "Compliance", "Correct a wrong prescription-to-sale link", ["/sales/pos"], "A link is final; no reversal exists.", "Reversal entry with reason and permission; the old link stays in history."),
  g("build", "pharmacist-sign", "Compliance", "Link a pharmacist to a login and sign bills", ["/compliance/pharmacists"], "Pharmacist records are not linked to a user account.", "Link to a user, record who dispensed on the bill, print the name and registration number."),
  g("build", "ledger-group-move", "Finance", "Move and delete ledger groups", ["/finance/account-groups"], "Ledger groups have create and rename only.", "Move and delete own groups when empty and balanced; system groups stay protected."),
  g("build", "branch-off", "Administration", "Switch a branch off", ["/admin/branches"], "No way to deactivate a branch.", "Deactivate with guard rules (stock, open documents, last branch), hidden from new documents, history kept."),
  g("build", "activity-branch", "Administration", "Branch filter on activity", ["/activity"], "Audit entries do not record a branch.", "Record branch_id on new audit entries and add the filter."),
  g("build", "claim-edit", "Purchase", "Edit a saved supplier or customer claim", ["/purchase/claims"], "Claims can only be cancelled and re-entered.", "Allow editing while still open, with audit."),
  g("build", "card-terminals", "Administration", "Card terminals in payment settings (ADM-02)", ["/admin/payment-modes"], "No fields are defined for card terminals.", "Terminal master per branch (name, provider, id) used by the split-payment screen. No card data stored."),
  g("build", "help-calls", "Support", "Handle set-up call requests", ["/onboarding/help"], "Requests are stored; no staff screen assigns or confirms them.", "Platform screen to assign, schedule and close requests, with a confirmation email."),

  g("connect", "po-details-received", "Purchase", "Received quantity, status and linked bills on a purchase order", ["/purchase/orders/detail"], "Goods receipts and purchase invoices exist, but the order page shows neither.", "Return received and pending quantity per line, order status, linked receipts and invoices; show them."),
  g("connect", "expired-by-supplier", "Inventory", "Expired stock by supplier on the expiry screens", ["/inventory/expired", "/inventory/expiry"], "GET /api/v1/stock/expiry/suppliers exists and Reports use it; these screens still say not built.", "Add the supplier view to both screens and remove the notes."),
  g("connect", "expiry-actions", "Inventory", "Return, discount and transfer actions on expiring stock", ["/inventory/expiry"], "The API marks all three unavailable, although purchase returns, pricing and transfers exist.", "Enable each action and open its screen with the chosen batches."),
  g("connect", "held-resume", "Sales", "Resume a held bill from the held-bills list", ["/sales/pos"], "HeldBillService says the billing screen is not built.", "Enable RESUME and open the bill in the counter; remove the old reason."),

  g("stale", "stale-counter", "Sales", "Screens that say counter billing is not built", ["/compliance/alerts", "/compliance/registers", "/sales/pos", "/sales/invoices", "/masters/items/bundles"], "POS exists (/api/v1/pos/bills) with prescription check, safety check and bundles.", "Check what each screen claims against the counter, fix the wording, and build any piece that really is missing."),
  g("stale", "stale-dispatch", "Wholesale", "Screens that say dispatch, challan or dispatch scanning is not built", ["/sales/orders", "/sales/orders/new", "/sales/challans"], "Delivery challans, dispatch and /wholesale/dispatch/check exist.", "Replace the notes with links to the real screens."),
  g("stale", "stale-receiving", "Purchase", "Screens that say goods receiving is not built", ["/purchase/orders/detail", "/purchase/orders"], "Goods receipts exist.", "Replace the notes with real figures or links."),
  g("stale", "stale-stockcount", "Inventory", "Reconciliation says stock count is not built", ["/inventory/reconciliation"], "/api/v1/stock-counts and the count screen exist.", "Link to stock count and remove the note."),
  g("stale", "stale-batch", "Inventory", "Batch screens say 'who bought it' and supplier return are not built", ["/inventory/batches/detail", "/inventory/recalls"], "Batch-wise sales with recipients (RPT-14) and purchase returns exist.", "Link to the recall list and the purchase return; keep only the MRP revision note."),
  g("stale", "stale-misc", "Inventory", "Other old notes: low-stock ordering, destruction record", ["/inventory/low-stock", "/inventory/damaged"], "/inventory/reorder and /api/v1/stock-destructions exist.", "Link to the real screens and remove the notes."),

  g("external", "sms", "Messaging", "SMS invitations, bill SMS and OTP", ["/admin/users"], "Built, with a Fast2SMS adapter tested against a stub. It needs a Fast2SMS account and a DLT registration.", "Set MENO_SMS_PROVIDER=fast2sms, the key and the DLT ids (notification/AGENTS.md lists the texts to register), then send one test."),
  g("external", "gst-provider", "GST", "Real e-invoice and e-way bill provider", ["/gst"], "The connection to a GST provider (GSP) is built and tested against a stub. It needs a GSP account.", "Onboard a GSP, then verify on its sandbox before switching on."),
  g("external", "platform-payments", "Platform", "Online payment for Marunthagam subscriptions and payment links", ["/admin/billing"], "Payment links, the webhook and reconciliation are built and tested against a stub. They need Razorpay keys.", "Set MENO_BILLING_RAZORPAY_KEY_ID, _KEY_SECRET and _WEBHOOK_SECRET with test keys first, then pay one test bill."),
  g("external", "without-bill", "Sales", "Sales return without the original bill", ["/sales/returns/new"], "The rule is not confirmed.", "Research and record the rule, then build it as a setting that is off by default."),
  g("external", "mobile", "Mobile", "Mobile app, including the stock count app (MOB-01 to MOB-05)", ["mobile:/stock-count"], "apps/mobile holds only a README, although the Hub counts its phase as complete.", "Deferred by ADR-0008. Needs that ADR to be accepted before any code."),
  g("external", "crash-halt", "Platform", "Stop a desktop rollout automatically on crashes", ["/platform/releases"], "Needs crash reports from the desktop app.", "Add crash reporting to the desktop app, then a halt threshold as configuration."),
];

const COMMON = `Rules:
- Read AGENTS.md and the AGENTS.md of every folder you touch, then search the code first: part of this may already exist. If it is already built, say so and only fix the wording.
- Branch from develop (feature/… or bugfix/…). Never commit to main or develop. No AI attribution.
- Database → backend (tenant_id, RLS, permission, audit, cross-tenant test, OpenAPI + api-client) → screen on the real API.
- Money is exact, stock is ledger-only, posted documents are reversed and never edited. No hard-coded business values.
- A missing legal or tax rule: research official sources, record it in docs/compliance/RESEARCHED_ANSWERS.md, build it as configuration (unsure = off).
- Remove the "Not built yet" message from the screen, then update CURRENT_STATE.md.`;

const RULES = `${COMMON}
- Open one PR into develop. Do not tick or accept anything in the Hub.`;

/** A gap prompt ends at the merge: the PR's "Gaps:" line is what moves the item to Done on the page. */
const gapRules = (id: string) => `${COMMON}
- Open one PR into develop with this line in its description, then merge it yourself (self-merge gate, AGENTS.md §8 step 7):
  Gaps: ${id}
  The merge moves this item to Done on Hub → Not built yet. Put the line in only when everything under "Done when" is built; otherwise leave it out and say what is left.`;

export function gapPrompt(x: Gap): string {
  return `${x.kind === "stale" ? "Fix this outdated message in Marunthagam" : "Build this missing feature in Marunthagam, end to end"}: ${x.title} (${x.area}).

Screens: ${x.routes.join(", ")}
Today: ${x.evidence}
Done when: ${x.todo}

${gapRules(x.id)}`;
}

export function noticePrompt(route: string, items: { file: string; line: number; text: string }[]): string {
  return `The Marunthagam screen ${route} shows "not built" messages. For each one, check the code: if the feature exists, fix the message and link to it; if not, build it end to end.

${items.map((n) => `- ${n.file}:${n.line}: "${n.text}"`).join("\n")}

${RULES}`;
}

export function unverifiedPrompt(area: string, note: string): string {
  return `Verify this Marunthagam area, which docs/planning/CURRENT_STATE.md marks as not verified: ${area}

Notes: ${note}

Run it for real: compile, backend tests, web tests, and walk the screen against a running API. Fix what fails, then update the CURRENT_STATE.md row with what you actually proved. Branch from develop, one PR into develop, no AI attribution, do not tick or accept anything in the Hub.`;
}
