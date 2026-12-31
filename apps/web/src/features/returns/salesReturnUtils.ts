import { d, fixed } from "@marunthagam/billing-engine";
import { isApiError } from "@marunthagam/api-client";
import { SALES_RETURN_QTY_PATTERN, isUnreturned } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";

export const SALES_RETURN_PERMISSION = "returns.sales.view";
export const WALK_IN_CUSTOMER = "Walk-in customer";
export const SALES_RETURN_EMPTY = "No sales returns yet. Returns appear here once counter billing and returns are in.";
export const SALES_RETURN_EMPTY_FILTERED = "No sales returns match.";

/** The name kept on the return (or the customer's); a walk-in with no name reads "Walk-in customer". */
export const customerLabel = (name: string | null | undefined): string => (name && name.trim() ? name.trim() : WALK_IN_CUSTOMER);

/** "1 line" / "3 lines" for the return's line count. */
export const linesText = (count: number | undefined): string => `${count ?? 0} ${count === 1 ? "line" : "lines"}`;

/** marunthagam-api writes the RETURNS_SALES_ messages for people, so they are shown as sent; the shared codes get their usual wording. */
export function salesReturnErrorMessage(error: unknown, fallback: string): string {
  if (isApiError(error) && (error.code.startsWith("RETURNS_SALES_") || error.code.startsWith("RETURNS_NO_BILL_") || error.code === "RETURNS_QTY_EXCEEDS_SOLD" || error.code === "RETURNS_EXCHANGE_NO_VALUE") && error.detail) return error.detail;
  if (isApiError(error) && error.status === 405) return "The server can't change a saved return yet. It needs the next update."; // an API older than this screen
  if (isApiError(error) && error.code === "COMMON_IDEMPOTENCY_MISMATCH") return "This return was already sent with different details. Check it and save again.";
  return problemMessage(error, fallback);
}

/** A bad date range is a problem with what was picked, not a failed load, so the screen says so and offers no "Try again". */
export const isDateRangeError = (error: unknown): boolean => isApiError(error) && error.code === "RETURNS_SALES_DATE_RANGE_INVALID";

/** What a line says about going back on the shelf. Only a line marked saleable is restocked when the return is posted. */
export function restockLabel(state: string | undefined): string {
  switch (state) {
    case "SALEABLE":
      return "Saleable, goes back to stock";
    case "NOT_SALEABLE":
      return "Not saleable, not restocked";
    case "PENDING":
      return "Not decided yet";
    default: {
      const t = (state ?? "").replaceAll("_", " ").toLowerCase().trim();
      return t ? t.charAt(0).toUpperCase() + t.slice(1) : "Unknown";
    }
  }
}

/** The details page of one return: served at /sales/returns/detail?id= because the static export can't pre-render ids (ADR-0003). */
export const SALES_RETURNS_HREF = "/sales/returns/";
export const salesReturnHref = (id: string): string => `/sales/returns/detail/?id=${encodeURIComponent(id)}`;

/** The short mark on a line of the details page. Only a line marked saleable goes back on the shelf, and only when the return is posted. */
export function restockMark(state: string | undefined): string {
  switch (state) {
    case "SALEABLE":
      return "Goes back to stock";
    case "NOT_SALEABLE":
      return "Not saleable, stays out";
    case "PENDING":
      return "Decide at posting";
    default:
      return restockLabel(state);
  }
}

/** The label of an action the API lists as not available. */
export function actionLabel(key: string | undefined): string {
  switch (key) {
    case "NEW_RETURN":
      return "New sales return";
    case "EXCHANGE":
      return "Exchange";
    default: {
      const t = (key ?? "").replaceAll("_", " ").toLowerCase().trim();
      return t ? t.charAt(0).toUpperCase() + t.slice(1) : "Action";
    }
  }
}

/** "12.0000" → "12", "2.5000" → "2.5": quantities and rates are stored at 4 decimals but read without the trailing zeros. */
export const plainNumber = (v: string | undefined): string => (v ? d(v).toString() : "");

export const NEW_SALES_RETURN_HREF = "/sales/returns/new/";
/** The same form for an exchange: the return is then settled by a credit for the next bill. */
export const EXCHANGE_HREF = `${NEW_SALES_RETURN_HREF}?exchange=1`;
export const EXCHANGE = "EXCHANGE";
/** The counter with the credit of an exchanged return ready to use. Never the code: it is as good as cash. */
export const exchangeBillHref = (returnId: string) => `/sales/pos/?exchange=${encodeURIComponent(returnId)}`;
/** The new-return form opened on one invoice. */
export const returnHref = (invoiceId: string) => `${NEW_SALES_RETURN_HREF}?invoice=${encodeURIComponent(invoiceId)}`;
/** A return without the bill (RET-09), when the shop allows it. */
export const NO_BILL_RETURN_HREF = `${NEW_SALES_RETURN_HREF}?nobill=1`;
/** Posting one pays money out with no bill to show for it, so it needs its own permission. */
export const NO_BILL_POST_PERMISSION = "returns.sales.nobill";
/** What stands where the invoice number would. */
export const NO_BILL = "Without a bill";
/** The same form on a saved draft. */
export const editReturnHref = (id: string) => `${NEW_SALES_RETURN_HREF}?edit=${encodeURIComponent(id)}`;
export const canEditReturn = (r: { status?: string; invoice?: unknown }): boolean => r.status === "DRAFT" && Boolean(r.invoice);
export const SALES_RETURN_MANAGE_PERMISSION = "returns.sales.manage";

/** What each restock choice is called on the new-return form (the codes come from the API's options). */
export function restockChoiceLabel(state: string | undefined): string {
  switch (state) {
    case "SALEABLE":
      return "Goes back to stock";
    case "NOT_SALEABLE":
      return "Not saleable";
    case "PENDING":
      return "Decide at posting";
    default:
      return restockLabel(state);
  }
}

/**
 * Estimated refund for one line: quantity x rate, plus the line's GST, at 4 decimals; "" until the quantity is a valid
 * amount above 0. Exact decimals (billing-engine); the API works out the real figures, with rounding, when the return is posted.
 */
export function estimatedLineRefund(qty: string, rate: string | undefined, gstRate: string | undefined): string {
  const q = qty.trim();
  if (!SALES_RETURN_QTY_PATTERN.test(q) || isUnreturned(q) || !rate) return "";
  return fixed(d(q).times(rate).times(d(1).plus(d(gstRate || "0").div(100))), 4);
}

/** The total of the lines' estimates, as 4-decimal text. */
export const estimatedRefundTotal = (parts: readonly string[]): string => fixed(parts.reduce((sum, p) => sum.plus(p || "0"), d(0)), 4);
