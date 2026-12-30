import { isApiError } from "@marunthagam/api-client";
import type { Tint } from "@marunthagam/ui";
import { problemMessage } from "@/lib/problem";

export const CUSTOMER_CLAIMS_HREF = "/wholesale/claims/";
export const NEW_CUSTOMER_CLAIM_HREF = "/wholesale/claims/new/";
export const TRACKING_RETAILERS_HREF = "/purchase/claims/?view=retailers";
export const editCustomerClaimHref = (id: string) => `${NEW_CUSTOMER_CLAIM_HREF}?edit=${id}`;
export const CUSTOMER_CLAIM_NUMBER_SERIES_HREF = "/admin/number-series/";
export const CUSTOMER_CLAIM_NOT_BUILT = "Stock is not changed and no credit note is posted: a claim is a record until you resolve it with the credit note you gave.";

/** Status as the API sends it → label and badge tint. Unknown statuses are shown as sent, in sentence case. */
export function customerClaimStatus(status: string | undefined): { label: string; tint: Tint } {
  switch (status) {
    case "OPEN":
      return { label: "Open", tint: "amber" };
    case "RESOLVED":
      return { label: "Resolved by credit note", tint: "green" };
    case "REJECTED":
      return { label: "Refused", tint: "red" };
    case "CANCELLED":
      return { label: "Cancelled", tint: "slate" };
    default: {
      const t = (status ?? "").toLowerCase();
      return { label: t ? t.charAt(0).toUpperCase() + t.slice(1) : "Unknown", tint: "slate" };
    }
  }
}

/** Resolve, refuse and cancel are all possible only while the claim is open (the API checks again). */
export const canAnswerCustomerClaim = (status: string | undefined) => status === "OPEN";

/** Friendly messages for the codes this feature knows; the screens never show raw server text for any other code. */
const MESSAGES: Record<string, string> = {
  COMMON_VERSION_CONFLICT: "Someone else changed this claim just now. The list has been reloaded; check it and try again.",
  COMMON_PRECONDITION_REQUIRED: "Reload the page and try again.",
  COMMON_IDEMPOTENCY_MISMATCH: "This claim was already saved with different details. Reload the page and start a new claim.",
  COMMON_PERMISSION_DENIED: "You don't have permission to do this. Ask the business owner if you need it.",
  TENANCY_NUMBER_SERIES_MISSING: "Numbering for customer claims isn't set up for this branch and year. Ask the business owner to add a Customer claim series under Number series.",
  TENANCY_NUMBER_SERIES_INACTIVE: "The customer claim series for this branch is switched off. Ask the business owner to turn it on under Number series.",
  TENANCY_NUMBER_SERIES_EXHAUSTED: "The customer claim series for this branch has run out of numbers. Ask the business owner to extend it under Number series.",
  RETURNS_CUSTOMER_CLAIM_NOT_FOUND: "This claim doesn't exist any more.",
  RETURNS_CUSTOMER_CLAIM_NOT_OPEN: "This claim is already closed, so it can't be changed. The list has been reloaded.",
  RETURNS_CUSTOMER_CLAIM_CUSTOMER_INACTIVE: "This customer is not active, so you can't record a claim for them.",
  RETURNS_CUSTOMER_CLAIM_INVOICE_REF_INVALID: "The bill number is too long.",
  RETURNS_CLAIM_NO_BRANCH: "You are not assigned to a branch yet. Ask the owner to add you to one.",
  RETURNS_CLAIM_NO_FINANCIAL_YEAR: "There is no financial year set up for today. Ask the business owner to add it.",
  RETURNS_CLAIM_BRANCH_REQUIRED: "Choose the branch the claim is recorded at.",
  RETURNS_CLAIM_BRANCH_INVALID: "Choose one of the branches you work at.",
  RETURNS_CLAIM_TYPE_INVALID: "Choose what the claim is for.",
  RETURNS_CLAIM_LINES_REQUIRED: "Add at least one medicine to the claim.",
  RETURNS_CLAIM_ITEM_REQUIRED: "Choose the medicine.",
  RETURNS_CLAIM_ITEM_NOT_FOUND: "A medicine on the claim doesn't exist any more. Remove it and try again.",
  PARTY_CUSTOMER_NOT_FOUND: "This customer doesn't exist.",
  RETURNS_CLAIM_QTY_INVALID: "Enter a quantity above 0 and below 100000, with up to 3 decimals.",
  RETURNS_CLAIM_RATE_INVALID: "Enter a rate above 0 and below 1000000, with up to 4 decimals.",
  RETURNS_CLAIM_BATCH_INVALID: "The batch number is too long.",
  RETURNS_CLAIM_DUPLICATE_BATCH: "This medicine with the same batch is already on the claim. Add its quantity to that line instead.",
  RETURNS_CLAIM_CREDIT_NO_INVALID: "Enter the credit note number.",
  RETURNS_CLAIM_CREDIT_DATE_INVALID: "Check the credit note date: not after today and not before the claim was recorded.",
  RETURNS_CLAIM_CREDIT_AMOUNT_INVALID: "Enter an amount above 0, with up to 4 decimals.",
};
/** Codes whose server text names a limit or a medicine, so it is more useful than a generic line (all user-written). */
const SERVER_TEXT = new Set(["RETURNS_CLAIM_TOO_MANY_LINES", "RETURNS_CLAIM_REASON_INVALID", "RETURNS_STATUS_INVALID", "RETURNS_DATE_RANGE_INVALID", "RETURNS_CLAIM_NOTES_INVALID", "RETURNS_CLAIM_ITEM_INACTIVE", "RETURNS_SEARCH_TOO_SHORT"]);

export function customerClaimErrorMessage(error: unknown, fallback: string): string {
  if (!isApiError(error)) return fallback;
  const known = MESSAGES[error.code];
  if (known) return known;
  if (SERVER_TEXT.has(error.code)) return problemMessage(error, fallback);
  // Codes shared by every screen (validation, network, 401/403/5xx) have their own friendly wording in problemMessage.
  return error.code.startsWith("HTTP_") || error.code === "NETWORK_ERROR" || error.code === "COMMON_VALIDATION_FAILED" ? problemMessage(error, fallback) : fallback;
}

const STALE = new Set(["COMMON_VERSION_CONFLICT", "RETURNS_CUSTOMER_CLAIM_NOT_OPEN"]);
export const isCustomerClaimStale = (error: unknown) => isApiError(error) && STALE.has(error.code);
export const isCustomerClaimNumberSeriesMissing = (error: unknown) => isApiError(error) && error.code.startsWith("TENANCY_NUMBER_SERIES_");

/** Today in the person's own timezone as yyyy-mm-dd (a date picker's max, never a server date). */
export const todayIso = () => {
  const n = new Date();
  return `${n.getFullYear()}-${String(n.getMonth() + 1).padStart(2, "0")}-${String(n.getDate()).padStart(2, "0")}`;
};
