import { isApiError } from "@marunthagam/api-client";
import { d, fixed } from "@marunthagam/billing-engine";
import type { Tint } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";

export const SALES_ORDERS_HREF = "/sales/orders/";
export const NEW_SALES_ORDER_HREF = "/sales/orders/new/";
/** Query id, not a path id: the static export can't pre-render ids (ADR-0003). */
export const editSalesOrderHref = (id: string): string => `/sales/orders/edit/?id=${encodeURIComponent(id)}`;
export const NUMBER_SERIES_HREF = "/admin/number-series/";
/**
 * "Pending orders" (WHS-02, /sales/orders?status=pending) = confirmed orders not yet dispatched. Dispatch does not exist
 * yet, so for now that is every CONFIRMED order; the list maps the word to the API status.
 */
export const PENDING_STATUS = "pending";
export const statusFromQuery = (value: string | null): string | undefined => {
  if (!value) return undefined;
  if (value.toLowerCase() === PENDING_STATUS) return "CONFIRMED";
  const upper = value.toUpperCase();
  return ["DRAFT", "CONFIRMED", "CANCELLED"].includes(upper) ? upper : undefined;
};

/** Status as the API sends it → label and badge tint. Unknown statuses are shown as sent, in sentence case. */
export function salesOrderStatus(status: string | undefined): { label: string; tint: Tint } {
  switch (status) {
    case "DRAFT":
      return { label: "Draft", tint: "slate" };
    case "CONFIRMED":
      return { label: "Confirmed", tint: "green" };
    case "CANCELLED":
      return { label: "Cancelled", tint: "red" };
    default: {
      const t = (status ?? "").toLowerCase();
      return { label: t ? t.charAt(0).toUpperCase() + t.slice(1) : "Unknown", tint: "slate" };
    }
  }
}

export const canConfirm = (status: string | undefined) => status === "DRAFT";
/** A draft we typed ourselves. An order a retailer sent has a source that is not in the list a person chooses from. */
export const canEdit = (order: { status?: string; source?: string }, sources: { code?: string }[] | undefined) => order.status === "DRAFT" && (sources ?? []).some((s) => s.code === order.source);
export const canCancel = (status: string | undefined) => status === "DRAFT" || status === "CONFIRMED";

/** Friendly messages for the codes this feature knows; the order screens never show raw server text for any other code. */
const MESSAGES: Record<string, string> = {
  COMMON_VERSION_CONFLICT: "Someone else changed this order just now. The list has been reloaded; check it and try again.",
  COMMON_PRECONDITION_REQUIRED: "Reload the page and try again.",
  COMMON_IDEMPOTENCY_MISMATCH: "This order was already saved with different details. Reload the page and start a new order.",
  TENANCY_NUMBER_SERIES_MISSING: "Numbering for sales orders isn't set up for this branch and year. Ask the business owner to add a Sales order series under Number series.",
  TENANCY_NUMBER_SERIES_INACTIVE: "The sales order series for this branch is switched off. Ask the business owner to turn it on under Number series.",
  TENANCY_NUMBER_SERIES_EXHAUSTED: "The sales order series for this branch has run out of numbers. Ask the business owner to extend it under Number series.",
  SALES_ORDER_NOT_FOUND: "This sales order doesn't exist any more.",
  SALES_ORDER_NOT_DRAFT: "Only a draft order can be confirmed. The list has been reloaded.",
  SALES_ORDER_NOT_CANCELLABLE: "This order is already cancelled.",
  SALES_ORDER_NO_LINES: "Add at least one medicine before confirming the order.",
  SALES_ORDER_NO_BRANCH: "You are not assigned to a branch yet. Ask the owner to add you to one.",
  SALES_ORDER_NO_FINANCIAL_YEAR: "There is no financial year set up for today. Ask the business owner to add it.",
  SALES_ORDER_BRANCH_REQUIRED: "Choose the branch this order is for.",
  SALES_ORDER_BRANCH_INVALID: "Choose one of the branches you work at.",
  SALES_ORDER_LINES_REQUIRED: "Add at least one medicine to the order.",
  SALES_ORDER_QTY_INVALID: "Enter a quantity above 0 and below 100000, with up to 3 decimals.",
  SALES_ORDER_FREE_QTY_INVALID: "Enter a free quantity of 0 or more and below 100000, with up to 3 decimals.",
  SALES_ORDER_RATE_INVALID: "Enter a rate of 0 or more and below 1000000, with up to 4 decimals.",
  SALES_ORDER_DISCOUNT_INVALID: "Enter a discount from 0 to 100 %, with up to 2 decimals.",
  SALES_ORDER_SOURCE_INVALID: "Choose how the order came in.",
  SALES_ORDER_EXPECTED_DATE_INVALID: "The expected date can't be before the order date.",
  SALES_ORDER_DUPLICATE_ITEM: "This medicine is already on the order. Change its quantity instead.",
  SALES_ORDER_CUSTOMER_INACTIVE: "This customer is not active, so you can't take an order from them.",
  PARTY_CUSTOMER_NOT_FOUND: "This customer doesn't exist.",
  SALES_ORDER_ITEM_NOT_FOUND: "A medicine on the order doesn't exist any more. Remove it and try again.",
  COMMON_PERMISSION_DENIED: "You don't have permission to do this. Ask the business owner if you need it.",
};
/** Codes whose server text names the medicine, the limit or the amounts, so it is more useful than the generic line above (all user-written). */
const SERVER_TEXT = new Set(["INVENTORY_ITEM_PROHIBITED", "SALES_ORDER_ITEM_INACTIVE", "CATALOG_ITEM_DISCONTINUED", "SALES_ORDER_TOO_MANY_LINES", "SALES_ORDER_REASON_INVALID", "SALES_ORDER_STATUS_INVALID", "SALES_ORDER_DATE_RANGE_INVALID", "SALES_ORDER_DISCOUNT_ABOVE_CAP", "SALES_CREDIT_LIMIT_EXCEEDED", "SALES_SEARCH_TOO_SHORT"]);

export function salesOrderErrorMessage(error: unknown, fallback: string): string {
  if (!isApiError(error)) return fallback;
  const known = MESSAGES[error.code];
  if (known) return known;
  if (SERVER_TEXT.has(error.code)) return problemMessage(error, fallback);
  // Codes shared by every screen (validation, network, 401/403/5xx) have their own friendly wording in problemMessage.
  return error.code.startsWith("HTTP_") || error.code === "NETWORK_ERROR" || error.code === "COMMON_VALIDATION_FAILED" ? problemMessage(error, fallback) : fallback;
}

export const isStale = (error: unknown) => isApiError(error) && (error.code === "COMMON_VERSION_CONFLICT" || error.code === "SALES_ORDER_NOT_DRAFT" || error.code === "SALES_ORDER_NOT_CANCELLABLE");
export const isNumberSeriesMissing = (error: unknown) => isApiError(error) && error.code.startsWith("TENANCY_NUMBER_SERIES_");

/** Qty / rate as the API prints them ("10.000", "98.5000") → what the person types ("10", "98.5"): text only, no arithmetic. */
export function trimDecimal(value: string): string {
  return value.includes(".") ? value.replace(/0+$/, "").replace(/\.$/, "") : value;
}

const NUMBER = /^\d+(\.\d+)?$/;

/** A line's amount = qty x rate less the discount, at 4 decimals, half up, exactly as the API stores it; "" while a figure is not a number yet. */
export function salesLineAmount(qty: string, rate: string, discountPct: string): string {
  const q = qty.trim();
  const r = rate.trim();
  const p = discountPct.trim() === "" ? "0" : discountPct.trim();
  if (!NUMBER.test(q) || !NUMBER.test(r) || !NUMBER.test(p)) return "";
  return fixed(d(q).times(d(r)).times(d(100).minus(d(p))).div(100), 4);
}

/** GST on a line's amount at 2 decimals, for showing only: the order keeps no tax, its invoice does. 0 while the rate isn't known. */
export const salesLineTax = (taxable: string, gstPct: string | undefined): string => fixed(d(taxable).times(gstPct ?? "0").div(100), 2);

/** The subtotal of the lines as the API will add them (stored 4-decimal amounts); lines that are not numbers yet count as 0. */
export function salesOrderSubtotal(lines: { qty: string; rate: string; discountPct: string }[]): string {
  return fixed(lines.reduce((sum, l) => sum.plus(d(salesLineAmount(l.qty ?? "", l.rate ?? "", l.discountPct ?? "") || "0")), d(0)), 4);
}
