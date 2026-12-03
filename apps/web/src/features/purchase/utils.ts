import { isApiError } from "@meno/api-client";
import { d, fixed } from "@meno/billing-engine";
import type { Tint } from "@meno/ui";
import { problemMessage } from "@/lib/problem";

export const ORDERS_HREF = "/purchase/orders/";
export const NEW_ORDER_HREF = "/purchase/orders/new/";
export const NUMBER_SERIES_HREF = "/admin/number-series/";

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

export const canIssue = (status: string | undefined) => status === "DRAFT";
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
  PURCHASE_ORDER_NOT_DRAFT: "Only a draft order can be issued. The list has been reloaded.",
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
const SERVER_TEXT = new Set(["PURCHASE_ORDER_ITEM_INACTIVE", "CATALOG_ITEM_DISCONTINUED", "PURCHASE_ORDER_TOO_MANY_LINES", "PURCHASE_ORDER_REASON_INVALID", "PURCHASE_ORDER_STATUS_INVALID", "PURCHASE_ORDER_DATE_RANGE_INVALID", "PURCHASE_SEARCH_TOO_SHORT"]);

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
