import { isApiError } from "@marunthagam/api-client";
import type { Tint } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";

export const CHALLANS_HREF = "/sales/challans/";
export const NEW_CHALLAN_HREF = "/sales/challans/new/";
export const DISPATCH_HREF = "/wholesale/dispatch/";
export const NUMBER_SERIES_HREF = "/admin/number-series/";
export const STATUSES = ["PACKED", "DISPATCHED", "DELIVERED", "CANCELLED"];

export const statusFromQuery = (value: string | null): string | undefined => {
  const upper = (value ?? "").toUpperCase();
  return STATUSES.includes(upper) ? upper : undefined;
};

/** Status as the API sends it → label and badge tint. Unknown statuses are shown as sent, in sentence case. */
export function challanStatus(status: string | undefined): { label: string; tint: Tint } {
  switch (status) {
    case "PACKED":
      return { label: "Packed", tint: "amber" };
    case "DISPATCHED":
      return { label: "Dispatched", tint: "blue" };
    case "DELIVERED":
      return { label: "Delivered", tint: "green" };
    case "CANCELLED":
      return { label: "Cancelled", tint: "red" };
    default: {
      const t = (status ?? "").toLowerCase();
      return { label: t ? t.charAt(0).toUpperCase() + t.slice(1) : "Unknown", tint: "slate" };
    }
  }
}

export const canDispatch = (s: string | undefined) => s === "PACKED";
export const canCancelChallan = (s: string | undefined) => s === "PACKED";
export const canUpdateLr = (s: string | undefined) => s === "DISPATCHED";
/** Sent goods that no invoice billed yet. */
export const canInvoiceChallan = (c: { status?: string; invoiceNo?: string }) => (c.status === "DISPATCHED" || c.status === "DELIVERED") && !c.invoiceNo;
export const canDeliver = (s: string | undefined) => s === "DISPATCHED";

/** Friendly messages for the codes this feature knows; never raw server text for any other code. */
const MESSAGES: Record<string, string> = {
  COMMON_VERSION_CONFLICT: "Someone else changed this challan just now. The list has been reloaded; check it and try again.",
  COMMON_PRECONDITION_REQUIRED: "Reload the page and try again.",
  COMMON_IDEMPOTENCY_MISMATCH: "This challan was already saved for a different order. Reload the page and start again.",
  COMMON_PERMISSION_DENIED: "You don't have permission to do this. Ask the business owner if you need it.",
  TENANCY_NUMBER_SERIES_MISSING: "Numbering for delivery challans isn't set up for this branch and year. Ask the business owner to add a Delivery challan series under Number series.",
  TENANCY_NUMBER_SERIES_INACTIVE: "The delivery challan series for this branch is switched off. Ask the business owner to turn it on under Number series.",
  TENANCY_NUMBER_SERIES_EXHAUSTED: "The delivery challan series for this branch has run out of numbers. Ask the business owner to extend it under Number series.",
  SALES_ORDER_NOT_FOUND: "This sales order doesn't exist any more.",
  SALES_CHALLAN_NOT_FOUND: "This delivery challan doesn't exist any more.",
  SALES_CHALLAN_ORDER_NOT_CONFIRMED: "Only a confirmed order can be packed.",
  SALES_CHALLAN_BRANCH_INVALID: "This order belongs to a branch you don't work at.",
  SALES_CHALLAN_NO_FINANCIAL_YEAR: "There is no financial year set up for today. Ask the business owner to add it.",
  SALES_CHALLAN_LINES_REQUIRED: "Enter the quantity to pack for at least one medicine.",
  SALES_CHALLAN_LINE_NOT_FOUND: "A medicine on this form isn't on the order. Reload the page and try again.",
  SALES_CHALLAN_DUPLICATE_LINE: "A medicine is on the challan twice.",
  SALES_CHALLAN_PARCELS_INVALID: "Enter the number of parcels, from 1 to 999.",
  SALES_CHALLAN_VEHICLE_INVALID: "Enter the vehicle number with 4 to 15 letters or digits, e.g. TN 09 AB 1234.",
  SALES_CHALLAN_LR_INVALID: "Enter the L.R. number (up to 30 characters); an L.R. date needs one.",
  SALES_CHALLAN_LR_DATE_INVALID: "The L.R. date can't be before the challan date.",
  SALES_CHALLAN_TRANSPORTER_INVALID: "This transporter isn't available. Choose another one.",
  SALES_CHALLAN_RECEIVED_BY_INVALID: "Enter who received the parcels (up to 100 characters).",
  SALES_CHALLAN_NOT_PACKED: "Only a packed challan can be dispatched. The list has been reloaded.",
  SALES_CHALLAN_NOT_DISPATCHED: "This challan isn't dispatched (or is already delivered). The list has been reloaded.",
  SALES_CHALLAN_ORDER_MIXED: "Choose challans of one order. Each order gets its own invoice.",
  SALES_ORDER_NOT_CONFIRMED: "This order is no longer confirmed, so its challans can't be invoiced.",
  SALES_ORDER_QTY_EXCEEDS_PENDING: "Some of these goods were already invoiced from the order. Reload to see what is left.",
  SALES_CHALLAN_NOT_CANCELLABLE: "Only a packed challan can be cancelled. The list has been reloaded.",
};
/** Codes whose server text names the medicine or the limit, so it is more useful than a generic line (all user-written). */
const SERVER_TEXT = new Set(["SALES_CHALLAN_ALREADY_INVOICED", "SALES_CHALLAN_NOT_SENT", "SALES_CHALLAN_INVOICE_QTY_MISMATCH", "SALES_ORDER_BATCH_INVALID", "INVENTORY_INSUFFICIENT_STOCK", "SALES_CHALLAN_QTY_EXCEEDS_ORDER", "SALES_CHALLAN_TOO_MANY_LINES", "SALES_CHALLAN_REASON_INVALID", "SALES_CHALLAN_STATUS_INVALID", "SALES_CHALLAN_DATE_RANGE_INVALID", "SALES_SEARCH_TOO_SHORT"]);

export function challanErrorMessage(error: unknown, fallback: string): string {
  if (!isApiError(error)) return fallback;
  const known = MESSAGES[error.code];
  if (known) return known;
  if (SERVER_TEXT.has(error.code)) return problemMessage(error, fallback);
  return error.code.startsWith("HTTP_") || error.code === "NETWORK_ERROR" || error.code === "COMMON_VALIDATION_FAILED" ? problemMessage(error, fallback) : fallback;
}

export const isStale = (error: unknown) => isApiError(error) && ["COMMON_VERSION_CONFLICT", "SALES_CHALLAN_NOT_PACKED", "SALES_CHALLAN_NOT_DISPATCHED", "SALES_CHALLAN_NOT_CANCELLABLE"].includes(error.code);
export const isNumberSeriesMissing = (error: unknown) => isApiError(error) && error.code.startsWith("TENANCY_NUMBER_SERIES_");

/** Qty as the API prints it ("10.000") → what the person types ("10"): text only, no arithmetic. */
export function trimDecimal(value: string): string {
  return value.includes(".") ? value.replace(/0+$/, "").replace(/\.$/, "") : value;
}

export type ChallanRef = { id: string; docNo: string; version: number; docDate: string; lrNo?: string; lrDate?: string; customerId?: string };
