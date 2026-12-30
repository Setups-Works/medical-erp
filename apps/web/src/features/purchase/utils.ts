import { isApiError, type PurchaseOrderDetail, type PurchaseTile } from "@marunthagam/api-client";
import { d, fixed } from "@marunthagam/billing-engine";
import { formatDate, formatMoney, type Tint } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";

export const ORDERS_HREF = "/purchase/orders/";
export const NEW_ORDER_HREF = "/purchase/orders/new/";
export const NEW_INVOICE_HREF = "/purchase/invoices/new/";
export const NUMBER_SERIES_HREF = "/admin/number-series/";
/** Full order page: /purchase/orders/[id] in PAGES.md, served with the id in the query because the static export can't pre-render ids (ADR-0003). */
export const orderHref = (id: string) => `/purchase/orders/detail/?id=${encodeURIComponent(id)}`;
/** Change a draft order (PUT /purchase-orders/{id}); the id is in the query for the same static-export reason. */
export const editOrderHref = (id: string) => `/purchase/orders/edit/?id=${encodeURIComponent(id)}`;

/** "04 Dec 2026, 14:05" in the browser's time zone, from an ISO timestamp; "" when missing or not a date. */
export function formatStamp(value: string | null | undefined): string {
  if (!value) return "";
  const t = new Date(value);
  if (Number.isNaN(t.getTime())) return "";
  const two = (n: number) => String(n).padStart(2, "0");
  const time = `${two(t.getHours())}:${two(t.getMinutes())}`;
  const date = formatDate(value);
  return `${date}, ${time}`;
}

export type TimelineStep = { key: "created" | "issued" | "cancelled"; label: string; at: string };

/** Created, Issued and Cancelled with the times the API holds; a step with no time is not drawn (no guessing, e.g. an order cancelled from draft was never issued). */
export function orderTimeline(o: { createdAt?: string; issuedAt?: string; cancelledAt?: string }): TimelineStep[] {
  const steps: TimelineStep[] = [];
  if (o.createdAt) steps.push({ key: "created", label: "Created", at: o.createdAt });
  if (o.issuedAt) steps.push({ key: "issued", label: "Issued", at: o.issuedAt });
  if (o.cancelledAt) steps.push({ key: "cancelled", label: "Cancelled", at: o.cancelledAt });
  return steps;
}

/** Status as the API sends it → label and badge tint. Unknown statuses are shown as sent, in sentence case. */
export function orderStatus(status: string | undefined): { label: string; tint: Tint } {
  switch (status) {
    case "DRAFT":
      return { label: "Draft", tint: "slate" };
    case "ISSUED":
      return { label: "Issued", tint: "blue" };
    case "CANCELLED":
      return { label: "Cancelled", tint: "red" };
    default: {
      const t = (status ?? "").toLowerCase();
      return { label: t ? t.charAt(0).toUpperCase() + t.slice(1) : "Unknown", tint: "slate" };
    }
  }
}

/** How much of an order has arrived, from what its goods received notes brought in for each line. */
export function orderReceiving(order: { status?: string; lines?: { qty?: string; receivedQty?: string }[] }): { label: string; tint: Tint; note: string } {
  const lines = order.lines ?? [];
  const some = lines.some((l) => d(l.receivedQty ?? "0").greaterThan(0));
  if (order.status === "DRAFT") return { label: "Not issued yet", tint: "slate", note: "Issue the order first; goods can be received against an issued order." };
  if (order.status === "CANCELLED") return { label: "Cancelled", tint: "red", note: some ? "Goods received before it was cancelled are shown on each line." : "Nothing was received against this order." };
  if (lines.length > 0 && lines.every((l) => d(l.receivedQty ?? "0").greaterThanOrEqualTo(d(l.qty ?? "0")))) return { label: "Fully received", tint: "green", note: "Everything on this order has arrived." };
  return some
    ? { label: "Partly received", tint: "amber", note: "Some goods have arrived. The Received column shows how much of each medicine." }
    : { label: "Nothing received yet", tint: "blue", note: "No goods received note names this order yet." };
}

/** Purchase invoice status as the API sends it → label and badge tint. Unknown statuses are shown as sent, in sentence case. */
export function invoiceStatus(status: string | undefined): { label: string; tint: Tint } {
  switch (status) {
    case "DRAFT":
      return { label: "Draft", tint: "slate" };
    case "POSTED":
      return { label: "Posted", tint: "green" };
    case "REVERSED":
      return { label: "Reversed", tint: "red" };
    default: {
      const t = (status ?? "").toLowerCase();
      return { label: t ? t.charAt(0).toUpperCase() + t.slice(1) : "Unknown", tint: "slate" };
    }
  }
}

export const canIssue = (status: string | undefined) => status === "DRAFT";
export const canEdit = (status: string | undefined) => status === "DRAFT";
export const canCancel = (status: string | undefined) => status === "DRAFT" || status === "ISSUED";

/** Friendly messages for the codes this feature knows; the order screens never show raw server text for any other code. */
const MESSAGES: Record<string, string> = {
  COMMON_VERSION_CONFLICT: "Someone else changed this order just now. The list has been reloaded; check it and try again.",
  COMMON_PRECONDITION_REQUIRED: "Reload the page and try again.",
  COMMON_IDEMPOTENCY_MISMATCH: "This order was already saved with different details. Reload the page and start a new order.",
  TENANCY_NUMBER_SERIES_MISSING: "Numbering for purchase orders isn't set up for this branch and year. Ask the business owner to add a Purchase order series under Number series.",
  TENANCY_NUMBER_SERIES_INACTIVE: "The purchase order series for this branch is switched off. Ask the business owner to turn it on under Number series.",
  TENANCY_NUMBER_SERIES_EXHAUSTED: "The purchase order series for this branch has run out of numbers. Ask the business owner to extend it under Number series.",
  PURCHASE_ORDER_NOT_FOUND: "This purchase order doesn't exist any more.",
  PURCHASE_ORDER_NOT_DRAFT: "This order is no longer a draft, so it can't be changed or issued. Reload to see it.",
  PURCHASE_ORDER_NOT_CANCELLABLE: "This order is already cancelled.",
  PURCHASE_ORDER_NO_LINES: "Add at least one medicine before issuing the order.",
  PURCHASE_ORDER_NO_BRANCH: "You are not assigned to a branch yet. Ask the owner to add you to one.",
  PURCHASE_ORDER_NO_FINANCIAL_YEAR: "There is no financial year set up for today. Ask the business owner to add it.",
  PURCHASE_ORDER_BRANCH_REQUIRED: "Choose the branch this order is for.",
  PURCHASE_ORDER_BRANCH_INVALID: "Choose one of the branches you work at.",
  PURCHASE_ORDER_LINES_REQUIRED: "Add at least one medicine to the order.",
  PURCHASE_ORDER_QTY_INVALID: "Enter a quantity above 0 and below 100000, with up to 3 decimals.",
  PURCHASE_ORDER_RATE_INVALID: "Enter a rate of 0 or more and below 1000000, with up to 4 decimals.",
  PURCHASE_ORDER_EXPECTED_DATE_INVALID: "The expected date can't be before the order date.",
  PURCHASE_ORDER_DUPLICATE_ITEM: "This medicine is already on the order. Change its quantity instead.",
  PURCHASE_ORDER_SUPPLIER_INACTIVE: "This supplier is not active, so you can't order from them.",
  PARTY_SUPPLIER_NOT_FOUND: "This supplier doesn't exist.",
  PURCHASE_ORDER_ITEM_NOT_FOUND: "A medicine on the order doesn't exist any more. Remove it and try again.",
  COMMON_PERMISSION_DENIED: "You don't have permission to do this. Ask the business owner if you need it.",
};
/** Codes whose server text names the medicine or the limit, so it is more useful than the generic line above (all user-written). */
const SERVER_TEXT = new Set(["INVENTORY_ITEM_PROHIBITED", "PURCHASE_ORDER_APPROVAL_REQUIRED", "TRADE_ORDER_NOT_EDITABLE", "PURCHASE_ORDER_ITEM_INACTIVE", "CATALOG_ITEM_DISCONTINUED", "PURCHASE_ORDER_TOO_MANY_LINES", "PURCHASE_ORDER_REASON_INVALID", "PURCHASE_ORDER_STATUS_INVALID", "PURCHASE_ORDER_DATE_RANGE_INVALID", "PURCHASE_INVOICE_STATUS_INVALID", "PURCHASE_INVOICE_DATE_RANGE_INVALID", "PURCHASE_SEARCH_TOO_SHORT"]);

export function orderErrorMessage(error: unknown, fallback: string): string {
  if (!isApiError(error)) return fallback;
  const known = MESSAGES[error.code];
  if (known) return known;
  if (SERVER_TEXT.has(error.code)) return problemMessage(error, fallback);
  // Codes shared by every screen (validation, network, 401/403/5xx) have their own friendly wording in problemMessage.
  return error.code.startsWith("HTTP_") || error.code === "NETWORK_ERROR" || error.code === "COMMON_VALIDATION_FAILED" ? problemMessage(error, fallback) : fallback;
}

export const isStale = (error: unknown) => isApiError(error) && (error.code === "COMMON_VERSION_CONFLICT" || error.code === "PURCHASE_ORDER_NOT_DRAFT" || error.code === "PURCHASE_ORDER_NOT_CANCELLABLE");
export const isNumberSeriesMissing = (error: unknown) => isApiError(error) && error.code.startsWith("TENANCY_NUMBER_SERIES_");

/** Qty / rate as the API prints them ("10.000", "98.5000") → what the person types ("10", "98.5"): text only, no arithmetic. */
export function trimDecimal(value: string): string {
  return value.includes(".") ? value.replace(/0+$/, "").replace(/\.$/, "") : value;
}

/** A line's amount = qty x rate at 4 decimals, half up, exactly as the API stores it; "" while either is not a number yet. */
export function lineAmount(qty: string, rate: string): string {
  const q = qty.trim();
  const r = rate.trim();
  if (!/^\d+(\.\d+)?$/.test(q) || !/^\d+(\.\d+)?$/.test(r)) return "";
  return fixed(d(q).times(d(r)), 4);
}

/** The order subtotal: the sum of the 4-decimal line amounts (never of rounded displays), like the API. */
export function orderSubtotal(lines: readonly { qty: string; rate: string }[]): string {
  return fixed(lines.reduce((sum, l) => sum.plus(lineAmount(l.qty, l.rate) || "0"), d(0)), 4);
}

/** Tile order and titles. Tiles the server doesn't send are not drawn; keys we don't know are shown after these, titled from the key. */
export const TILE_TITLES: Record<string, string> = {
  OPEN_POS: "Open purchase orders",
  PENDING_GRNS: "Pending goods received",
  PAYABLES_DUE: "Payables due",
  PRICE_CHANGES: "Price changes",
};

const TILE_UNITS: Record<string, [one: string, many: string]> = {
  OPEN_POS: ["order waiting for goods", "orders waiting for goods"],
  PENDING_GRNS: ["order line still to come", "order lines still to come"],
  PRICE_CHANGES: ["medicine cost more or less than last time", "medicines cost more or less than last time"],
};
const TILE_HREFS: Record<string, string> = {
  OPEN_POS: "/purchase/orders/",
  PENDING_GRNS: "/purchase/pending/",
  PRICE_CHANGES: "/purchase/price-analysis/",
};

/** The small words under a count; none for money. */
export function tileUnit(key: string | undefined, value: string): string | undefined {
  const units = key ? TILE_UNITS[key] : undefined;
  return units ? (value.trim() === "1" ? units[0] : units[1]) : undefined;
}

/** The page behind a tile's figure. */
export const tileHref = (key: string | undefined): string | undefined => (key ? TILE_HREFS[key] : undefined);

const ORDER = Object.keys(TILE_TITLES);

/** "OPEN_POS" -> "Open purchase orders"; an unknown key "FOO_BAR" -> "Foo bar" so a new server tile still reads sensibly. */
export function tileTitle(key: string | undefined): string {
  if (!key) return "Figure";
  const known = TILE_TITLES[key];
  if (known) return known;
  const words = key.replaceAll("_", " ").toLowerCase().trim();
  return words ? words.charAt(0).toUpperCase() + words.slice(1) : "Figure";
}

/** Known tiles first in the fixed order, then any others as the server sent them. */
export function sortTiles(tiles: readonly PurchaseTile[]): PurchaseTile[] {
  const rank = (t: PurchaseTile) => {
    const i = ORDER.indexOf(t.key ?? "");
    return i === -1 ? ORDER.length : i;
  };
  return [...tiles].sort((a, b) => rank(a) - rank(b));
}

export type TileView = { kind: "value"; value: string } | { kind: "unavailable"; reason?: string };

/**
 * What a tile shows: money with its symbol, a count as the server sent it.
 * No value (null, undefined or blank) is "not available", whatever the status says, so nothing is ever shown as 0.
 */
export function tileView(tile: PurchaseTile): TileView {
  const value = tile.value?.trim();
  if (value) return { kind: "value", value: tile.key === "PAYABLES_DUE" ? formatMoney(value) : (tile.value as string) };
  return { kind: "unavailable", reason: tile.reason?.trim() || undefined };
}

/** The order as a WhatsApp message. */
export const orderText = (o: PurchaseOrderDetail): string =>
  [`Purchase order ${o.docNo} dated ${formatDate(o.docDate)}`, ...(o.lines ?? []).map((l) => `${l.itemName} x ${l.qty}`), o.expectedDate ? `Needed by ${formatDate(o.expectedDate)}` : ""].filter(Boolean).join("\n");
