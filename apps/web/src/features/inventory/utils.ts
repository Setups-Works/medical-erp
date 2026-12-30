import type { InventoryTile, StockLine } from "@marunthagam/api-client";
import { formatCount, formatMoney, type Tint } from "@marunthagam/ui";
import { MIN_SEARCH } from "@/features/catalog/utils";
import type { BatchStatus, StockView } from "./queries";

/** Tile order and titles. Tiles the server doesn't send are not drawn; keys we don't know are shown after these, titled from the key. */
export const TILE_TITLES: Record<string, string> = {
  STOCK_VALUE: "Stock value",
  LOW_STOCK: "Low stock",
  NEAR_EXPIRY: "Near expiry",
  EXPIRED: "Expired",
  DEAD_STOCK: "Dead stock",
  PENDING_GRNS: "Pending GRNs",
};

const ORDER = Object.keys(TILE_TITLES);

/** "STOCK_VALUE" -> "Stock value"; an unknown key "FOO_BAR" -> "Foo bar" so a new server tile still reads sensibly. */
export function tileTitle(key: string | undefined): string {
  if (!key) return "Figure";
  const known = TILE_TITLES[key];
  if (known) return known;
  const words = key.replaceAll("_", " ").toLowerCase().trim();
  return words ? words.charAt(0).toUpperCase() + words.slice(1) : "Figure";
}

/** Known tiles first in the fixed order, then any others as the server sent them. */
export function sortTiles(tiles: readonly InventoryTile[]): InventoryTile[] {
  const rank = (t: InventoryTile) => {
    const i = ORDER.indexOf(t.key ?? "");
    return i === -1 ? ORDER.length : i;
  };
  return [...tiles].sort((a, b) => rank(a) - rank(b));
}

export type TileView = { kind: "value"; value: string } | { kind: "unavailable"; reason?: string };

/**
 * What a tile shows. A value string is shown as the server sent it (never parsed or formatted: it may be money).
 * No value (null, undefined or blank) is "not available", whatever the status says, so nothing is ever shown as 0.
 */
export function tileView(tile: InventoryTile): TileView {
  const value = tile.value?.trim();
  if (value) return { kind: "value", value: tile.value as string };
  return { kind: "unavailable", reason: tile.reason?.trim() || undefined };
}

// ---------------------------------------------------------------- dashboard tiles: what is shown

/** Tiles whose value is a money amount; the others the dashboard shows today are counts of batches. */
const MONEY_TILES = new Set(["STOCK_VALUE"]);
const BATCH_COUNT_TILES = new Set(["NEAR_EXPIRY", "EXPIRED"]);
/** Low stock counts medicines (per branch) at or below their reorder level, out of stock included. */
const REORDER_COUNT_TILES = new Set(["LOW_STOCK"]);

/** A tile's value in words: money as rupees, a batch count with Indian digit grouping, anything else as the server sent it. */
export function tileText(key: string | undefined, value: string): string {
  if (key && MONEY_TILES.has(key)) return formatMoney(value);
  if (key && (BATCH_COUNT_TILES.has(key) || REORDER_COUNT_TILES.has(key)) && /^\d+$/.test(value.trim())) return formatCount(Number(value.trim()));
  return value;
}

/** The small word under a count tile ("batches"; "1 batch" when it is one); none for money. */
export function tileUnit(key: string | undefined, value: string): string | undefined {
  if (key && REORDER_COUNT_TILES.has(key)) return value.trim() === "1" ? "medicine at or below its reorder level" : "medicines at or below their reorder level";
  if (key === "DEAD_STOCK") return value.trim() === "1" ? "medicine that has stopped selling" : "medicines that have stopped selling";
  if (key === "PENDING_GRNS") return value.trim() === "1" ? "order line still to come" : "order lines still to come";
  if (!key || !BATCH_COUNT_TILES.has(key)) return undefined;
  return value.trim() === "1" ? "batch" : "batches";
}

/** Where a tile leads on the Stock overview, or nothing when it has no stock view (the others wait for their pages). */
export function tileStockHref(key: string | undefined): string | undefined {
  if (key === "STOCK_VALUE") return STOCK_HREF;
  if (key === "NEAR_EXPIRY") return `${STOCK_HREF}?view=NEAR_EXPIRY`;
  if (key === "EXPIRED") return `${STOCK_HREF}?view=EXPIRED`;
  return undefined;
}

/** Where the Low stock tile leads, for people who may see that page. */
export const tileLowStockHref = (key: string | undefined): string | undefined => (key === "LOW_STOCK" ? LOW_STOCK_HREF : undefined);

// ---------------------------------------------------------------- stock overview

export const STOCK_HREF = "/inventory/stock/";
export const STOCK_PERMISSION = "inventory.stock.view";

export const STOCK_VIEW_OPTIONS = [
  { value: "ALL", label: "All" },
  { value: "IN_STOCK", label: "In stock" },
  { value: "NEAR_EXPIRY", label: "Near expiry" },
  { value: "EXPIRED", label: "Expired" },
] as const;

/** The ?view= of a link, or All for anything else (a typed or stale link never breaks the page). */
export function parseStockView(raw: string | null | undefined): StockView {
  return STOCK_VIEW_OPTIONS.find((o) => o.value === raw)?.value ?? "ALL";
}

/** A 4-dp quantity string without trailing zeros: "120.0000" -> "120", "12.5000" -> "12.5", "-3.0000" -> "-3". String work only. */
export function formatQty(qty: string | null | undefined): string {
  if (qty === null || qty === undefined || qty.trim() === "") return "";
  const m = /^(-?)(\d+)(?:\.(\d+))?$/.exec(qty.trim());
  if (!m) return qty;
  const [, sign, whole = "0", frac = ""] = m;
  const trimmed = frac.replace(/0+$/, "");
  const intPart = whole.replace(/^0+(?=\d)/, "");
  const grouped = intPart.length > 3 ? intPart.slice(0, -3).replace(/\B(?=(\d{2})+(?!\d))/g, ",") + "," + intPart.slice(-3) : intPart;
  const isZero = intPart === "0" && trimmed === "";
  return `${sign && !isZero ? "−" : ""}${grouped}${trimmed ? `.${trimmed}` : ""}`;
}

/** A movement's signed quantity: "+120" for stock in, "−3" for stock out (a real minus sign, as formatMoney uses). */
export function signedQty(qty: string | null | undefined): string {
  const text = formatQty(qty);
  if (!text) return "";
  return text.startsWith("−") ? text : `+${text}`;
}

/** True when the signed quantity takes stock out. */
export const isStockOut = (qty: string | null | undefined) => (qty ?? "").trim().startsWith("-");

const MOVEMENT_WORDS: Record<string, string> = {
  PURCHASE: "Purchase received",
  SALE: "Sale",
  SALES_RETURN: "Sales return",
  PURCHASE_RETURN: "Purchase return",
  EXPIRY_RETURN: "Expiry return",
  TRANSFER_OUT: "Transfer out",
  TRANSFER_IN: "Transfer in",
  ADJUSTMENT: "Adjustment",
  OPENING: "Opening stock",
  COUNT: "Stock count",
};

/** "PURCHASE" -> "Purchase received"; a kind we don't know yet reads from its key ("NEW_KIND" -> "New kind"). */
export function movementLabel(type: string | null | undefined): string {
  return MOVEMENT_WORDS[type ?? ""] ?? words(type, "Movement");
}

/** The document a movement came from, in words: "PURCHASE_INVOICE" -> "Purchase invoice"; nothing for none. */
export function sourceLabel(type: string | null | undefined): string {
  return type?.trim() ? words(type, "") : "";
}

const BATCH_STATUS_WORDS: Record<string, string> = { ACTIVE: "Active", BLOCKED: "Blocked", RECALLED: "Recalled" };

/** The status filter: any status, or one of the closed list of batch statuses (DATA_MODEL.md, ck_batch_status). */
export const ANY = "ANY";
export const BATCH_STATUS_FILTER_OPTIONS = [
  { value: ANY, label: "Any status" },
  ...Object.entries(BATCH_STATUS_WORDS).map(([value, label]) => ({ value, label })),
];

/** A status filter value as the API takes it; "ANY" or anything unknown means no filter. */
export function parseBatchStatus(raw: string | null | undefined): BatchStatus | undefined {
  return raw === "ACTIVE" || raw === "BLOCKED" || raw === "RECALLED" ? raw : undefined;
}

/** A blocked or recalled batch is flagged; an active one needs no badge. */
export function batchStatusBadge(status: string | null | undefined): ExpiryTone {
  if (!status || status === "ACTIVE") return null;
  return { label: batchStatusLabel(status), tint: status === "RECALLED" ? "red" : "amber" };
}

/** The cost a batch is valued at, with where it came from: landed cost, else purchase rate, else none recorded. */
export function batchCost(batch: { landedCost?: string | null; purchaseRate?: string | null }): { amount: string; basis: string } | null {
  if (batch.landedCost?.trim()) return { amount: formatMoney(batch.landedCost), basis: "Landed cost" };
  if (batch.purchaseRate?.trim()) return { amount: formatMoney(batch.purchaseRate), basis: "Purchase rate" };
  return null;
}

/** A batch's status in words. */
export function batchStatusLabel(status: string | null | undefined): string {
  return BATCH_STATUS_WORDS[status ?? ""] ?? words(status, "Unknown");
}

export type ExpiryTone = { label: string; tint: Tint } | null;

/** Expiry state of a batch in words and colour; nothing for a batch that is fine. */
export function expiryBadge(state: string | null | undefined): ExpiryTone {
  if (state === "EXPIRED") return { label: "Expired", tint: "red" };
  if (state === "NEAR_EXPIRY") return { label: "Near expiry", tint: "amber" };
  return null;
}

/** The worst expiry state on a stock row: expired beats near expiry. */
export function rowExpiryBadge(line: Pick<StockLine, "hasExpired" | "hasNearExpiry">): ExpiryTone {
  if (line.hasExpired) return expiryBadge("EXPIRED");
  if (line.hasNearExpiry) return expiryBadge("NEAR_EXPIRY");
  return null;
}

/** "In 12 days" / "Expires today" / "Expired 5 days ago" from the API's daysToExpiry; nothing when unknown. */
export function daysToExpiryText(days: number | null | undefined): string {
  if (days === null || days === undefined) return "";
  if (days === 0) return "Expires today";
  const n = Math.abs(days);
  const unit = n === 1 ? "day" : "days";
  return days > 0 ? `In ${n} ${unit}` : `Expired ${n} ${unit} ago`;
}

/** A batch's value, or the honest words when no cost was recorded (never 0). */
export function batchValueText(value: string | null | undefined): string {
  return value?.trim() ? formatMoney(value) : "No cost recorded";
}

/** Whether the search text is long enough for the API (it refuses 1 letter with INVENTORY_SEARCH_TOO_SHORT). */
export const isSearchTooShort = (raw: string) => raw.trim().length > 0 && raw.trim().length < MIN_SEARCH;

function words(key: string | null | undefined, fallback: string): string {
  const w = (key ?? "").replaceAll("_", " ").toLowerCase().trim();
  return w ? w.charAt(0).toUpperCase() + w.slice(1) : fallback;
}

// ---------------------------------------------------------------- expiry dashboard (INV-05)

export const EXPIRY_HREF = "/inventory/expiry/";
export const EXPIRY_PERMISSION = "inventory.stock.view";
export const EXPIRED_WINDOW = "EXPIRED";

/** A tab's name from the API's window key: "30" -> "Next 30 days", "EXPIRED" -> "Expired". The numbers come from the API. */
export function windowLabel(window: string | null | undefined): string {
  if (window === EXPIRED_WINDOW) return "Expired";
  return window && /^\d+$/.test(window) ? `Next ${window} days` : words(window, "Window");
}

/** The tab order: the API's windows as sent (ascending), then Expired. */
export function windowKeys(windows: readonly number[] | null | undefined): string[] {
  return [...(windows ?? []).map(String), EXPIRED_WINDOW];
}

/** A window is cumulative (60 includes the 30 batches); say so under the tabs for any window but Expired. */
export function windowNote(window: string | null | undefined): string {
  if (window === EXPIRED_WINDOW) return "Batches that still have stock but are past their expiry date.";
  return `Batches with stock that expire within ${window ?? ""} days, the sooner windows included.`;
}

/** The count on a tab: "12" (never "0 batches" in a tab, just the number). */
export const countText = (n: number | null | undefined) => formatCount(n ?? 0);

/** "Expired" / "Expires today" / "Expires in 12 days" for a row's badge text; the colour comes from expiryBadge. */
export function expiryStateWords(days: number | null | undefined): string {
  if (days === null || days === undefined) return "No expiry";
  if (days < 0) return "Expired";
  if (days === 0) return "Expires today";
  return `Expires in ${days} ${days === 1 ? "day" : "days"}`;
}

/** Tone of a batch row by its days left: red once expired, amber when it is within the window. */
export const expiryRowTone = (days: number | null | undefined): ExpiryTone =>
  days === null || days === undefined ? null : days < 0 ? { label: "Expired", tint: "red" } : { label: expiryStateWords(days), tint: "amber" };

const ACTION_HREFS: Record<string, string> = { RETURN_TO_SUPPLIER: "/purchase/returns/new/", DISCOUNT: "/crm/offers/", TRANSFER: "/inventory/transfers/" };
export const actionHref = (key: string | undefined): string | undefined => (key ? ACTION_HREFS[key] : undefined);
const ACTION_LABELS: Record<string, string> = { RETURN_TO_SUPPLIER: "Return to supplier", DISCOUNT: "Discount", TRANSFER: "Transfer" };

/** An action key in words; a key we don't know reads from the key. */
export const actionLabel = (key: string | null | undefined) => ACTION_LABELS[key ?? ""] ?? words(key, "Action");

/** A link to the Stock overview for a medicine: the overview's search takes the medicine's name. */
export const stockSearchHref = (itemCode: string | null | undefined) => `${STOCK_HREF}?q=${encodeURIComponent(itemCode ?? "")}`;

// ---------------------------------------------------------------- quantities (exact: scaled whole numbers, never JS floats)

const QTY_SCALE = 4;

/** A decimal text ("12.5", "-3", "10.0000") as a whole number of 1/10 000 units, or null when it isn't a plain decimal. */
export function qtyUnits(text: string | null | undefined): bigint | null {
  const m = /^(-?)(\d{1,14})(?:\.(\d{1,4}))?$/.exec((text ?? "").trim());
  if (!m) return null;
  const [, sign, whole = "0", frac = ""] = m;
  const units = BigInt(whole + frac.padEnd(QTY_SCALE, "0"));
  return sign ? -units : units;
}

/** True when a decrease (negative change) is bigger than what is on hand. A change that can't be read is not flagged here (the schema says so). */
export function exceedsOnHand(change: string, onHand: string | null | undefined): boolean {
  const c = qtyUnits(change);
  const h = qtyUnits(onHand);
  return c !== null && h !== null && c < 0n && -c > h;
}

/** Does the sign of the change fit the reason's direction (ANY / DECREASE / INCREASE)? Unreadable or zero changes pass (other rules catch them). */
export function fitsDirection(direction: string | null | undefined, change: string): boolean {
  const c = qtyUnits(change);
  if (c === null || c === 0n) return true;
  if (direction === "DECREASE") return c < 0n;
  if (direction === "INCREASE") return c > 0n;
  return true;
}

/** The hint under the quantity box for a reason's direction. */
export function directionHint(direction: string | null | undefined): string {
  if (direction === "DECREASE") return "This reason takes stock out: enter a negative number, like -3.";
  if (direction === "INCREASE") return "This reason adds stock: enter a positive number, like 5.";
  return "Enter a negative number to take stock out (-3) or a positive one to add stock (5).";
}

// ---------------------------------------------------------------- stock adjustments (INV-07)

export const ADJUSTMENTS_HREF = "/inventory/adjustments/";
export const NEW_ADJUSTMENT_HREF = "/inventory/adjustments/new/";
export const ADJUSTMENT_VIEW = "inventory.adjustment.view";
export const ADJUSTMENT_CREATE = "inventory.adjustment.create";
export const ADJUSTMENT_APPROVE = "inventory.adjustment.approve";
export const RULE_SOMEONE_ELSE = "Someone else must approve it. Stock changes only when they do.";

export const ADJUSTMENT_STATUS_OPTIONS = [
  { value: "ALL", label: "All" },
  { value: "PENDING_APPROVAL", label: "Waiting for approval" },
  { value: "APPROVED", label: "Approved" },
  { value: "REJECTED", label: "Rejected" },
  { value: "CANCELLED", label: "Cancelled" },
] as const;

const STATUS: Record<string, { label: string; tint: Tint }> = {
  PENDING_APPROVAL: { label: "Waiting for approval", tint: "amber" },
  APPROVED: { label: "Approved", tint: "green" },
  REJECTED: { label: "Rejected", tint: "red" },
  CANCELLED: { label: "Cancelled", tint: "slate" },
};

/** A status in words and colour; an unknown one reads from its key. */
export const adjustmentStatus = (status: string | null | undefined): { label: string; tint: Tint } => STATUS[status ?? ""] ?? { label: words(status, "Unknown"), tint: "slate" };

/** One medicine batch as a picker row reads: "Paracetamol 500 mg Tablet · PCM-A1 · 120 on hand". */
export const batchLine = (b: { itemName?: string; batchNo?: string; qty?: string }) => `${b.itemName ?? ""} · ${b.batchNo ?? ""} · ${formatQty(b.qty) || "0"} on hand`;

/** Friendly words for the API's adjustment problems. Anything else shows the API's own sentence (problemMessage). */
export function adjustmentProblem(code: string | undefined, detail: string | undefined): string | undefined {
  switch (code) {
    case "TENANCY_NUMBER_SERIES_MISSING":
      return "No adjustment number series is set up for this branch. Ask the owner to add one in Number series.";
    case "INVENTORY_ADJUSTMENT_SELF_APPROVAL":
      return "You wrote this adjustment, so someone else has to decide it.";
    case "INVENTORY_ADJUSTMENT_NOT_PENDING":
      return "This adjustment was already decided or cancelled. Reload to see where it stands.";
    case "INVENTORY_ADJUSTMENT_CREATOR_ONLY":
      return "Only the person who wrote this adjustment can cancel it.";
    case "INVENTORY_FINANCIAL_YEAR_NOT_OPEN":
      return "No financial year is open for this branch today. Ask the owner to open one.";
    case "INVENTORY_ADJUSTMENT_MIXED_BRANCHES":
      return "One adjustment can cover only one branch. Remove the batches of the other branch.";
    case "INVENTORY_ADJUSTMENT_DUPLICATE_BATCH":
      return "Each batch can appear once. Combine the changes into one line.";
    case "INVENTORY_NEGATIVE_NOT_ALLOWED":
    case "INVENTORY_ADJUSTMENT_INCREASE_NOT_ALLOWED":
    case "INVENTORY_ADJUSTMENT_DIRECTION_MISMATCH":
    case "INVENTORY_ADJUSTMENT_REASON_UNKNOWN":
      return detail?.trim() || undefined; // these name the batch or the reason in the API's own sentence
    default:
      return undefined;
  }
}

// ---------------------------------------------------------------- racks (CAT-07)

export const RACKS_HREF = "/inventory/racks/";
export const RACK_VIEW = "catalog.rack.view";
export const RACK_MANAGE = "catalog.rack.manage";

export type BranchChoice = { id: string; name: string };

/** The branches a rack can go to: the branch list when the person may see it, plus any branch that already has racks, by name. */
export function branchChoices(listed: readonly { id?: string; name?: string }[] | undefined, racks: readonly { branchId?: string; branchName?: string }[]): BranchChoice[] {
  const byId = new Map<string, string>();
  for (const b of listed ?? []) if (b.id) byId.set(b.id, b.name ?? "");
  for (const r of racks) if (r.branchId && !byId.has(r.branchId)) byId.set(r.branchId, r.branchName ?? "");
  return [...byId].map(([id, name]) => ({ id, name })).sort((a, b) => a.name.localeCompare(b.name));
}

export const emptyRackForm = { branchId: "", code: "", name: "", note: "", active: true };

export const rackToForm = (r: { branchId?: string; code?: string; name?: string; note?: string; active?: boolean }) => ({
  branchId: r.branchId ?? "",
  code: r.code ?? "",
  name: r.name ?? "",
  note: r.note ?? "",
  active: r.active ?? true,
});

/** The note is optional: an empty box is sent as no note. */
export const noteOrUndefined = (note: string) => (note.trim() ? note.trim() : undefined);

// ---------------------------------------------------------------- batch categories (IJX-03)

export const BATCH_CATEGORY_VIEW = "inventory.batchcategory.view";
export const BATCH_CATEGORY_MANAGE = "inventory.batchcategory.manage";
export const emptyBatchCategoryForm = { code: "", name: "", description: "" };

/** The description box is optional: an empty box is sent as no description. */
export const descriptionOrUndefined = (description: string) => (description.trim() ? description.trim() : undefined);

// ---------------------------------------------------------------- low stock and reorder levels (INV-06)

export const LOW_STOCK_HREF = "/inventory/low-stock/";
export const LOWSTOCK_VIEW = "inventory.lowstock.view";
export const REORDER_MANAGE = "inventory.reorder.manage";
export const LOW_STOCK_NOT_BUILT = "To order these, raise an indent or a purchase order.";
export const SUGGESTION_NOTE = "The suggested order is the maximum minus what is on hand; with no maximum it is the reorder quantity (rule to be confirmed).";

export const LOW_VIEW_OPTIONS = [
  { value: "LOW", label: "Low + out" },
  { value: "OUT", label: "Out of stock" },
  { value: "ALL", label: "All" },
] as const;

/** A state in words and colour; the colour is never the only signal. */
export function lowStateBadge(state: string | null | undefined): { label: string; tint: Tint } {
  if (state === "OUT") return { label: "Out of stock", tint: "red" };
  if (state === "LOW") return { label: "Low", tint: "amber" };
  if (state === "OK") return { label: "Enough", tint: "green" };
  return { label: words(state, "Unknown"), tint: "slate" };
}

/** The suggested order, or the honest words when the level gives no basis for one. */
export const suggestedText = (qty: string | null | undefined) => (qty?.trim() ? formatQty(qty) : "No suggestion");

/** A level's quantity for an optional column: "Not set" for none. */
export const optionalQtyText = (qty: string | null | undefined) => (qty?.trim() ? formatQty(qty) : "Not set");

/** "10.5000" -> "10.5", "10.0000" -> "10", for editing in a box (no grouping commas); text work only. */
export function plainQty(qty: string | null | undefined): string {
  const t = (qty ?? "").trim();
  return t.includes(".") ? t.replace(/0+$/, "").replace(/\.$/, "") : t;
}

/** Blank boxes are sent as nothing. */
export const qtyOrUndefined = (text: string) => (text.trim() ? text.trim() : undefined);

export const emptyLevelForm = { itemId: "", branchId: "", minQty: "", maxQty: "", reorderQty: "" };

export const levelToForm = (l: { itemId?: string; branchId?: string; minQty?: string; maxQty?: string; reorderQty?: string }) => ({
  itemId: l.itemId ?? "",
  branchId: l.branchId ?? "",
  minQty: plainQty(l.minQty),
  maxQty: plainQty(l.maxQty),
  reorderQty: plainQty(l.reorderQty),
});

/** Which form box an API refusal belongs under. */
export const REORDER_API_FIELDS = {
  INVENTORY_REORDER_MAX_BELOW_MIN: "maxQty",
  INVENTORY_REORDER_QTY_INVALID: "reorderQty",
  INVENTORY_ITEM_NOT_FOUND: "itemId",
  INVENTORY_BRANCH_NOT_FOUND: "branchId",
} as const;

// ---------------------------------------------------------------- stock valuation (INV-10)

export const VALUATION_HREF = "/inventory/valuation/";
export const VALUATION_VIEW = "inventory.valuation.view";
/** How the page's figures were worked out; the method is a setting (Settings, Stock). */
export const valuationMethodNote = (method: string | undefined) =>
  method === "WEIGHTED_AVERAGE"
    ? "Valued at the weighted average cost of each medicine in each branch."
    : method === "FIFO"
      ? "Valued first in, first out: what is left is the newest stock that came in."
      : "Valued at each batch’s landed cost.";

export const GROUP_OPTIONS = [
  { value: "BRANCH", label: "Branch" },
  { value: "MEDICINE", label: "Medicine" },
] as const;

export const groupHeader = (groupBy: string) => (groupBy === "MEDICINE" ? "Medicine" : "Branch");

/** "3 batches have no cost recorded and count as 0." / "1 batch has …"; nothing when none. */
export function missingCostText(n: number | null | undefined): string {
  if (!n || n <= 0) return "";
  return n === 1 ? "1 batch has no cost recorded and counts as 0." : `${formatCount(n)} batches have no cost recorded and count as 0.`;
}

/** "1 batch" / "12 batches". */
export const batchesText = (n: number | null | undefined) => `${formatCount(n ?? 0)} ${n === 1 ? "batch" : "batches"}`;

// ---------------------------------------------------------------- stock reconciliation (INV-12)

export const RECONCILIATION_HREF = "/inventory/reconciliation/";
export const RECONCILIATION_VIEW = "inventory.reconciliation.view";
export const RECONCILIATION_RUN = "inventory.reconciliation.run";
export const RECONCILIATION_NOTES = [
  "This compares each batch’s stock balance with its ledger of movements. To count the shelf against the system, use Stock audit.",
  "It only reports: it never changes a balance. A check also runs by itself every night.",
];

export const DRIFT_VIEW_OPTIONS = [
  { value: "DRIFT", label: "Differences" },
  { value: "ALL", label: "All batches" },
] as const;

/** The signed difference (balance minus ledger) in words; nothing when they agree. */
export function driftWords(difference: string | null | undefined): string {
  const t = (difference ?? "").trim();
  if (!t || !/[1-9]/.test(t)) return "Matches the ledger";
  return t.startsWith("-") ? "System shows less than the ledger" : "System shows more than the ledger";
}

/** True when the difference is not zero. */
export const hasDrift = (difference: string | null | undefined) => /[1-9]/.test((difference ?? "").trim());

/** The callout line for the summary: before any check, no drift, or "N batches differ". */
export function driftHeadline(driftCount: number | null | undefined): string {
  const n = driftCount ?? 0;
  if (n === 0) return "No drift: every batch balance matches its ledger.";
  return n === 1 ? "1 batch differs from its ledger." : `${formatCount(n)} batches differ from their ledger.`;
}

/** A run's status in words and colour. */
export function runStatus(status: string | null | undefined): { label: string; tint: Tint } {
  if (status === "CLEAN") return { label: "No drift", tint: "green" };
  if (status === "DRIFT") return { label: "Drift found", tint: "red" };
  return { label: words(status, "Unknown"), tint: "slate" };
}

/** Who or what ran a check: "Nightly check" or "Run by Asha". */
export function runTrigger(trigger: string | null | undefined, by: string | null | undefined): string {
  if (trigger === "SCHEDULED") return "Nightly check";
  return by?.trim() ? `Run by ${by.trim()}` : "Run by a person";
}

// ---------------------------------------------------------------- stock movement history (INV-02 / RPT-04)

export const MOVEMENTS_HREF = "/inventory/movements/";
export const MOVEMENT_PERMISSION = "inventory.stock.view";
/** Not a movement type: the choice that sends no `type`. The API's own types are upper case words, so this never clashes. */
export const ALL_TYPES = "ALL";
export const MOVEMENT_EMPTY = "No stock movements in this period. Movements appear when stock is received, sold, adjusted or counted.";
export const MOVEMENT_EMPTY_FILTERED = "No stock movements match these filters.";

export const DIRECTION_OPTIONS = [
  { value: "ALL", label: "All" },
  { value: "IN", label: "Inward" },
  { value: "OUT", label: "Outward" },
] as const;

/** The type choices: "All types" then each type the API listed, in words (a type we have no words for reads from its key). */
export const movementTypeOptions = (types: readonly string[] | undefined) => [{ value: ALL_TYPES, label: "All types" }, ...(types ?? []).map((t) => ({ value: t, label: movementLabel(t) }))];

/** "In" or "Out" from the sign, so the direction is a word and not only a colour. */
export const directionWord = (qty: string | null | undefined): "In" | "Out" => (isStockOut(qty) ? "Out" : "In");

/** The net quantity of the period with a sign ("+24", "−2", "0"); text work only. */
export function netText(qty: string | null | undefined): string {
  const text = formatQty(qty);
  if (!text || text === "0") return "0";
  return text.startsWith("−") ? text : `+${text}`;
}

/** Where a movement came from, in words: "Stock adjustment ADJ/26-27/000001", "Purchase invoice", or nothing for none. */
export function movementSourceText(m: { sourceType?: string; sourceNo?: string }): string {
  const label = sourceLabel(m.sourceType);
  return [label, m.sourceNo?.trim()].filter(Boolean).join(" ");
}

// ---------------------------------------------------------------- one batch (INV-20)

export const BATCH_BLOCK_PERMISSION = "inventory.batch.block";
export const MRP_REVISE_PERMISSION = "inventory.mrp.revise";
export const BATCH_LIST_HREF = "/inventory/batches/";
export const batchHref = (id: string) => `/inventory/batches/detail/?id=${encodeURIComponent(id)}`;

export type BatchMove = { status: "ACTIVE" | "BLOCKED" | "RECALLED"; label: string; done: string };
const RELEASE: BatchMove = { status: "ACTIVE", label: "Release", done: "released" };
const BLOCK: BatchMove = { status: "BLOCKED", label: "Block", done: "blocked" };
const RECALL: BatchMove = { status: "RECALLED", label: "Mark recalled", done: "marked recalled" };

/** The moves the API allows from a status (BatchStatusRules). A recalled batch can only be released. */
export function batchMoves(status: string | null | undefined): BatchMove[] {
  if (status === "BLOCKED") return [RECALL, RELEASE];
  if (status === "RECALLED") return [RELEASE];
  return [BLOCK, RECALL];
}

// ---------------------------------------------------------------- damage management (MKT-04)

export const DAMAGED_HREF = "/inventory/damaged/";
export const DAMAGED_PERMISSION = "inventory.adjustment.view";

export const DAMAGED_VIEW_OPTIONS = [
  { value: "ALL", label: "All" },
  { value: "UNCLAIMED", label: "Not yet claimed" },
] as const;

/** How much of a batch's damaged stock a breakage claim already covers, in words (the colour is never the only signal). */
export function claimCoverage(line: { damagedQty?: string | null; claimedQty?: string | null; unclaimedQty?: string | null }): { label: string; tint: Tint } {
  const left = (line.unclaimedQty ?? "").trim();
  const claimed = (line.claimedQty ?? "").trim();
  if (left && !/[1-9]/.test(left)) return { label: "Fully claimed", tint: "green" };
  if (claimed && /[1-9]/.test(claimed)) return { label: `${formatQty(line.unclaimedQty)} left to claim`, tint: "amber" };
  return { label: "Not claimed", tint: "red" };
}

// ---------------------------------------------------------------- expired stock (/inventory/expired; RPT-05)

export const EXPIRED_HREF = "/inventory/expired/";

/** How long ago a batch expired, from the API's days left (negative once expired): "10 days past expiry". */
export function daysPastExpiryText(days: number | null | undefined): string {
  if (days === null || days === undefined || days >= 0) return "";
  const n = Math.abs(days);
  return `${formatCount(n)} ${n === 1 ? "day" : "days"} past expiry`;
}

/** The choice that means "no category" in the pick list (a list can't hold an empty value). */
export const NO_BATCH_CATEGORY = "none";
