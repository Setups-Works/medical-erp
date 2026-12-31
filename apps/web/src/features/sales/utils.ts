import { formatMoney, type Tint } from "@marunthagam/ui";
import { isApiError, type RetailTile } from "@marunthagam/api-client";
import { problemMessage } from "@/lib/problem";

/** Tile order and titles. Tiles the server doesn't send are not drawn; keys we don't know are shown after these, titled from the key. */
export const TILE_TITLES: Record<string, string> = {
  COUNTER_SALES: "Counter sales",
  BILLS_TODAY: "Bills today",
  COLLECTIONS_BY_MODE: "Collections by mode",
  RETURNS: "Returns",
  TOP_ITEMS: "Top items",
};

const ORDER = Object.keys(TILE_TITLES);

/** "RETURNS" -> "Returns"; an unknown key "FOO_BAR" -> "Foo bar" so a new server tile still reads sensibly. */
export function tileTitle(key: string | undefined): string {
  if (!key) return "Figure";
  const known = TILE_TITLES[key];
  if (known) return known;
  const words = key.replaceAll("_", " ").toLowerCase().trim();
  return words ? words.charAt(0).toUpperCase() + words.slice(1) : "Figure";
}

/** Known tiles first in the fixed order, then any others as the server sent them. */
export function sortTiles(tiles: readonly RetailTile[]): RetailTile[] {
  const rank = (t: RetailTile) => {
    const i = ORDER.indexOf(t.key ?? "");
    return i === -1 ? ORDER.length : i;
  };
  return [...tiles].sort((a, b) => rank(a) - rank(b));
}

export type TileView = { kind: "value"; value: string } | { kind: "unavailable"; reason?: string };

/**
 * What a tile shows. Money is grouped from the server's decimal text (never parsed to a number), a count is shown as
 * sent and a day with no best seller says so. No value on a tile that isn't READY is "not available", never 0.
 */
export function tileView(tile: RetailTile): TileView {
  if (tile.status !== "READY") return { kind: "unavailable" };
  const value = tile.value?.trim();
  if (tile.kind === "TOP") return { kind: "value", value: value || "Nothing sold yet" };
  if (!value) return { kind: "unavailable" };
  return { kind: "value", value: tile.kind === "MONEY" ? formatMoney(value) : value };
}

/** "3 returns" under the Returns tile, "12 bills" under Counter sales; nothing where the count is the value itself. */
export function tileNote(tile: RetailTile): string | undefined {
  if (tile.count == null || (tile.key !== "COUNTER_SALES" && tile.key !== "RETURNS")) return undefined;
  const word = tile.key === "RETURNS" ? "return" : "bill";
  return `${tile.count} ${word}${tile.count === 1 ? "" : "s"}`;
}

// ---------------------------------------------------------------- sales invoice list (POS-20)

export const SALES_INVOICE_PERMISSION = "sales.invoice.view";
export const WALK_IN_CUSTOMER = "Walk-in customer";
export const SALES_INVOICE_EMPTY = "No sales invoices yet. Bills from the counter and new invoices appear here.";
export const WHOLESALE_INVOICE_EMPTY = "No wholesale invoices yet. Make one with New wholesale invoice or from a confirmed sales order.";
export const SALES_INVOICE_EMPTY_FILTERED = "No sales invoices match.";
export const SALES_INVOICES_HREF = "/sales/invoices/";

/** PAGES.md route /sales/invoices/[id]; served as /sales/invoices/detail?id= because the static export can't pre-render ids (ADR-0003). */
export const salesInvoiceHref = (id: string): string => `/sales/invoices/detail/?id=${encodeURIComponent(id)}`;

/** The wholesale invoice page (dispatch, charges, combined bill, e-invoice) of the same document. */
export const wholesaleInvoiceHref = (id: string): string => `/wholesale/invoices/detail/?id=${encodeURIComponent(id)}`;

/** A saved draft opened in the form it was typed in. */
export const draftHref = (id: string, saleType: string | undefined): string => `${saleType === "WHOLESALE" ? "/wholesale/billing/" : "/sales/invoices/new/"}?draft=${encodeURIComponent(id)}`;

/** True when an API money text is not zero ("0.0000" and blanks are zero), by digits only so no number maths touches money. */
export const hasAmount = (value: string | null | undefined): boolean => /[1-9]/.test(value ?? "");

/** An unknown, draft or other tenant's invoice (404) or a link that is not an id (400): both read "This invoice wasn't found". */
export const isInvoiceNotFound = (error: unknown): boolean => isApiError(error) && (error.status === 404 || error.status === 400);

/** Invoice status as the API sends it → label and badge tint. Unknown statuses are shown as sent, in sentence case. */
export function salesInvoiceStatus(status: string | undefined): { label: string; tint: Tint } {
  switch (status) {
    case "POSTED":
      return { label: "Posted", tint: "green" };
    case "CANCELLED":
      return { label: "Cancelled", tint: "red" };
    case "DRAFT":
      return { label: "Draft", tint: "slate" };
    default: {
      const t = (status ?? "").toLowerCase();
      return { label: t ? t.charAt(0).toUpperCase() + t.slice(1) : "Unknown", tint: "slate" };
    }
  }
}

/** The name kept on the invoice; a walk-in with no name (no customer) reads "Walk-in customer". */
export const customerLabel = (name: string | null | undefined): string => (name && name.trim() ? name.trim() : WALK_IN_CUSTOMER);

/** "1 line" / "3 lines" for the invoice's line count. */
export const linesText = (count: number | undefined): string => `${count ?? 0} ${count === 1 ? "line" : "lines"}`;

/** marunthagam-api writes the SALES_* messages for people, so they are shown as sent; the shared codes get their usual wording. */
export function salesInvoiceErrorMessage(error: unknown, fallback: string): string {
  if (isApiError(error) && error.code.startsWith("SALES_") && error.detail) return error.detail;
  return problemMessage(error, fallback);
}

/** A bad date range is a problem with what was picked, not a failed load, so the screen says so and offers no "Try again". */
export const isDateRangeError = (error: unknown): boolean => isApiError(error) && error.code === "SALES_DATE_RANGE_INVALID";

/** What an action the API lists as not available shows: the word "Not built yet" and the API's reason. */
export function actionLabel(key: string | undefined): string {
  switch (key) {
    case "REPRINT":
      return "Reprint";
    case "SHARE":
      return "Share";
    case "SHARE_WHATSAPP":
      return "Share on WhatsApp";
    case "SHARE_SMS":
      return "Share by SMS";
    case "CANCEL":
      return "Cancel invoice";
    default: {
      const t = (key ?? "").replaceAll("_", " ").toLowerCase().trim();
      return t ? t.charAt(0).toUpperCase() + t.slice(1) : "Action";
    }
  }
}
