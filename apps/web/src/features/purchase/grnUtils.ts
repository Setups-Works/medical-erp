import { isApiError, type GoodsReceiptDetail } from "@marunthagam/api-client";
import { d, fixed } from "@marunthagam/billing-engine";
import type { Tint } from "@marunthagam/ui";
import type { PurchaseLineForm } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";

export const GRN_HREF = "/purchase/grn/";
export const NEW_GRN_HREF = "/purchase/grn/new/";
export const editGrnHref = (id: string) => `${NEW_GRN_HREF}?edit=${id}`;
export const GRN_NUMBER_SERIES_HREF = "/admin/number-series/";
/** A note never moves stock itself: the supplier's bill does, so the same goods are not counted twice. */
export const GRN_STOCK_NOTE = "A note doesn't change stock by itself. Create the purchase invoice from it, then post the invoice into stock.";
/** The purchase invoice entry page, filled from this note. */
export const invoiceFromGrnHref = (id: string) => `/purchase/invoices/new/?grn=${encodeURIComponent(id)}`;

/** Status as the API sends it, to label and badge tint. Unknown statuses are shown as sent, in sentence case. */
export function grnStatus(status: string | undefined): { label: string; tint: Tint } {
  switch (status) {
    case "DRAFT":
      return { label: "Draft", tint: "slate" };
    case "CANCELLED":
      return { label: "Cancelled", tint: "red" };
    default: {
      const t = (status ?? "").toLowerCase();
      return { label: t ? t.charAt(0).toUpperCase() + t.slice(1) : "Unknown", tint: "slate" };
    }
  }
}

export const canEditGrn = (status: string | undefined) => status === "DRAFT";
export const canCancelGrn = (status: string | undefined) => status === "DRAFT";
/** A cancelled note can't be billed. */
export const canInvoiceGrn = (status: string | undefined) => status === "DRAFT";

/** Friendly messages for the codes this feature knows; the screens never show raw server text for any other code. */
const MESSAGES: Record<string, string> = {
  COMMON_VERSION_CONFLICT: "Someone else changed this goods received note just now. The list has been reloaded; check it and try again.",
  COMMON_PRECONDITION_REQUIRED: "Reload the page and try again.",
  COMMON_IDEMPOTENCY_MISMATCH: "This note was already saved with different details. Reload the page and start a new note.",
  COMMON_PERMISSION_DENIED: "You don't have permission to do this. Ask the business owner if you need it.",
  TENANCY_NUMBER_SERIES_MISSING: "Numbering for goods received notes isn't set up for this branch and year. Ask the business owner to add a Goods received note series under Number series.",
  TENANCY_NUMBER_SERIES_INACTIVE: "The goods received note series for this branch is switched off. Ask the business owner to turn it on under Number series.",
  TENANCY_NUMBER_SERIES_EXHAUSTED: "The goods received note series for this branch has run out of numbers. Ask the business owner to extend it under Number series.",
  PURCHASE_GRN_NOT_FOUND: "This goods received note doesn't exist any more.",
  PURCHASE_GRN_NOT_CANCELLABLE: "This goods received note is already cancelled. The list has been reloaded.",
  PURCHASE_GRN_NO_BRANCH: "You are not assigned to a branch yet. Ask the owner to add you to one.",
  PURCHASE_GRN_NO_FINANCIAL_YEAR: "There is no financial year set up for today. Ask the business owner to add it.",
  PURCHASE_GRN_BRANCH_REQUIRED: "Choose the branch the goods arrived at.",
  PURCHASE_GRN_BRANCH_INVALID: "Choose one of the branches you work at.",
  PURCHASE_GRN_LINES_REQUIRED: "Add at least one medicine to the goods received note.",
  PURCHASE_GRN_ITEM_REQUIRED: "Choose the medicine.",
  PURCHASE_GRN_ITEM_NOT_FOUND: "A medicine on the note doesn't exist any more. Remove it and try again.",
  PURCHASE_GRN_SUPPLIER_INACTIVE: "This supplier is not active, so you can't receive goods from them.",
  PARTY_SUPPLIER_NOT_FOUND: "This supplier doesn't exist.",
  PURCHASE_GRN_QTY_INVALID: "Enter a quantity of 0 or more and below 100000, with up to 3 decimals.",
  PURCHASE_GRN_MRP_INVALID: "Enter an MRP above 0 and below 1000000, with up to 4 decimals.",
  PURCHASE_GRN_NOTHING_RECEIVED: "Enter a received, free or damaged quantity above 0 for this medicine.",
  PURCHASE_GRN_DAMAGED_EXCEEDS_RECEIVED: "Damaged quantity can't be more than the quantity received.",
  PURCHASE_GRN_SHORT_AND_EXCESS: "A medicine can be short or excess, not both. Clear one of them.",
  PURCHASE_GRN_EXPIRY_REQUIRED: "Enter the expiry date.",
  PURCHASE_GRN_EXPIRY_BEFORE_MFG: "The expiry date must be after the manufacturing date.",
  PURCHASE_GRN_MFG_IN_FUTURE: "The manufacturing date can't be after today.",
  PURCHASE_GRN_CHALLAN_DATE_INVALID: "The challan date can't be after today.",
  PURCHASE_GRN_DUPLICATE_BATCH: "This medicine with the same batch and expiry is already on the note. Add its quantities to that line instead.",
  PURCHASE_GRN_BATCH_INVALID: "Enter the batch number.",
  PURCHASE_ORDER_NOT_FOUND: "A chosen purchase order doesn't exist any more.",
};
/** Codes whose server text names a limit or a medicine, so it is more useful than a generic line (all user-written). */
const SERVER_TEXT = new Set(["PURCHASE_GRN_TOO_MANY_LINES", "PURCHASE_GRN_REASON_INVALID", "PURCHASE_GRN_STATUS_INVALID", "PURCHASE_GRN_DATE_RANGE_INVALID", "PURCHASE_GRN_NOTES_INVALID", "PURCHASE_GRN_CHALLAN_NO_INVALID", "PURCHASE_GRN_ITEM_INACTIVE", "CATALOG_ITEM_DISCONTINUED", "PURCHASE_SEARCH_TOO_SHORT", "PURCHASE_GRN_TOO_MANY_ORDERS", "PURCHASE_GRN_ORDER_NOT_OPEN", "PURCHASE_GRN_ORDER_SUPPLIER_MISMATCH", "PURCHASE_GRN_ORDER_BRANCH_MISMATCH", "PURCHASE_GRN_ORDER_NOTHING_PENDING", "PURCHASE_GRN_ORDER_NO_MATCH"]);

export function grnErrorMessage(error: unknown, fallback: string): string {
  if (!isApiError(error)) return fallback;
  const known = MESSAGES[error.code];
  if (known) return known;
  if (SERVER_TEXT.has(error.code)) return problemMessage(error, fallback);
  // Codes shared by every screen (validation, network, 401/403/5xx) have their own friendly wording in problemMessage.
  return error.code.startsWith("HTTP_") || error.code === "NETWORK_ERROR" || error.code === "COMMON_VALIDATION_FAILED" ? problemMessage(error, fallback) : fallback;
}

export const isGrnStale = (error: unknown) => isApiError(error) && (error.code === "COMMON_VERSION_CONFLICT" || error.code === "PURCHASE_GRN_NOT_CANCELLABLE");
export const isGrnNumberSeriesMissing = (error: unknown) => isApiError(error) && error.code.startsWith("TENANCY_NUMBER_SERIES_");

/** A line's quantities as they are typed: empty means 0 (the API reads it the same way). Anything else is passed as typed. */
export const qtyOrUndefined = (v: string | undefined) => {
  const t = (v ?? "").trim();
  return t === "" ? undefined : t;
};

/** True when the expiry date is before the day of receipt (the expiry day itself is still good), like the API's `expired`. */
export const isExpiredOn = (expiry: string | undefined, today: string) => Boolean(expiry) && (expiry as string) < today;

const dec = (v: string | undefined) => {
  const t = (v ?? "").trim();
  return /^\d+(\.\d+)?$/.test(t) ? d(t) : d(0);
};

/** Sum of quantity texts at 3 decimals (decimal.js through billing-engine; never JS numbers). Entries that are not numbers yet count as 0. */
export function sumQty(values: readonly (string | undefined)[]): string {
  return fixed(values.reduce((sum, v) => sum.plus(dec(v)), d(0)), 3);
}

/** Qty as the API prints it ("10.000") for display without trailing zeros ("10", "2.5"): text only, no arithmetic. */
export function showQty(value: string | undefined): string {
  if (!value) return "0";
  return value.includes(".") ? value.replace(/0+$/, "").replace(/\.$/, "") : value;
}

/**
 * The purchase invoice lines of a note: good packs only (received less damaged), with the batch, expiry month and MRP as
 * received. Free is sent as counted, "0" included, so a scheme never adds packs that did not arrive. Prices are left for
 * the person to enter. An expired or fully damaged line can't go into stock; its medicine is returned in `leftOut`.
 */
export function invoiceLinesFromGrn(note: GoodsReceiptDetail, today: string): { lines: PurchaseLineForm[]; leftOut: string[] } {
  const lines: PurchaseLineForm[] = [];
  const leftOut: string[] = [];
  for (const l of note.lines ?? []) {
    const good = dec(l.receivedQty).minus(dec(l.damagedQty));
    const free = showQty(l.freeQty);
    if (l.expired || isExpiredOn(l.expiryDate, today) || (good.lte(0) && free === "0")) {
      leftOut.push(l.itemName ?? "");
      continue;
    }
    const [year, month] = (l.expiryDate ?? "").split("-");
    lines.push({
      itemId: l.itemId ?? "", itemName: l.itemName ?? "", batchNo: l.batchNo ?? "", expiry: year && month ? `${month}/${year}` : "",
      qty: showQty(fixed(good, 3)), freeQty: free, mrp: showQty(l.mrp),
      rate: "", ptr: "", pts: "", sellingRate: "", schemePct: "", discountPct: "", cashDiscountPct: "", specialDiscountPct: "",
    });
  }
  return { lines, leftOut };
}

export const todayIso = () => {
  const n = new Date();
  return `${n.getFullYear()}-${String(n.getMonth() + 1).padStart(2, "0")}-${String(n.getDate()).padStart(2, "0")}`;
};
