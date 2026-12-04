import type { InventoryTile, StockLine } from "@meno/api-client";
import { formatCount, formatMoney, type Tint } from "@meno/ui";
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

/** A tile's value in words: money as rupees, a batch count with Indian digit grouping, anything else as the server sent it. */
export function tileText(key: string | undefined, value: string): string {
  if (key && MONEY_TILES.has(key)) return formatMoney(value);
  if (key && BATCH_COUNT_TILES.has(key) && /^\d+$/.test(value.trim())) return formatCount(Number(value.trim()));
  return value;
}

/** The small word under a count tile ("batches"; "1 batch" when it is one); none for money. */
export function tileUnit(key: string | undefined, value: string): string | undefined {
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
