import { isApiError } from "@marunthagam/api-client";
import type { Tint } from "@marunthagam/ui";
import { CLAIM_QTY_PATTERN, CLAIM_RATE_PATTERN } from "@marunthagam/validation";
import { problemMessage } from "@/lib/problem";

export const CLAIMS_HREF = "/purchase/claims/";
export const NEW_CLAIM_HREF = "/purchase/claims/new/";
export const editClaimHref = (id: string) => `${NEW_CLAIM_HREF}?edit=${id}`;
export const CLAIM_NUMBER_SERIES_HREF = "/admin/number-series/";
export const CLAIM_NOT_BUILT = "Stock is not changed and no voucher is posted: a claim is a record until the supplier's credit note arrives.";

/** Status as the API sends it → label and badge tint. Unknown statuses are shown as sent, in sentence case. */
export function claimStatus(status: string | undefined): { label: string; tint: Tint } {
  switch (status) {
    case "OPEN":
      return { label: "Open", tint: "slate" };
    case "SUBMITTED":
      return { label: "Sent to supplier", tint: "amber" };
    case "SETTLED":
      return { label: "Credit note received", tint: "green" };
    case "REJECTED":
      return { label: "Refused", tint: "red" };
    case "CANCELLED":
      return { label: "Cancelled", tint: "red" };
    default: {
      const t = (status ?? "").toLowerCase();
      return { label: t ? t.charAt(0).toUpperCase() + t.slice(1) : "Unknown", tint: "slate" };
    }
  }
}

/** What the person can do with a claim in each status (the API checks again). */
export const canSendClaim = (status: string | undefined) => status === "OPEN";
/** A claim can be changed until it is sent to the supplier. */
export const canEditClaim = (status: string | undefined) => status === "OPEN";
export const canCancelClaim = (status: string | undefined) => status === "OPEN";
export const canAnswerClaim = (status: string | undefined) => status === "SUBMITTED";

/** Friendly messages for the codes this feature knows; the screens never show raw server text for any other code. */
const MESSAGES: Record<string, string> = {
  COMMON_VERSION_CONFLICT: "Someone else changed this claim just now. The list has been reloaded; check it and try again.",
  COMMON_PRECONDITION_REQUIRED: "Reload the page and try again.",
  COMMON_IDEMPOTENCY_MISMATCH: "This claim was already saved with different details. Reload the page and start a new claim.",
  COMMON_PERMISSION_DENIED: "You don't have permission to do this. Ask the business owner if you need it.",
  TENANCY_NUMBER_SERIES_MISSING: "Numbering for supplier claims isn't set up for this branch and year. Ask the business owner to add a Supplier claim series under Number series.",
  TENANCY_NUMBER_SERIES_INACTIVE: "The supplier claim series for this branch is switched off. Ask the business owner to turn it on under Number series.",
  TENANCY_NUMBER_SERIES_EXHAUSTED: "The supplier claim series for this branch has run out of numbers. Ask the business owner to extend it under Number series.",
  RETURNS_CLAIM_NOT_FOUND: "This claim doesn't exist any more.",
  RETURNS_CLAIM_NOT_SUBMITTABLE: "This claim is no longer open, so it can't be marked as sent. The list has been reloaded.",
  RETURNS_CLAIM_NOT_CANCELLABLE: "This claim was already sent or closed, so it can't be cancelled. The list has been reloaded.",
  RETURNS_CLAIM_NOT_ANSWERABLE: "This claim is not waiting for the supplier's answer. The list has been reloaded.",
  RETURNS_CLAIM_NO_BRANCH: "You are not assigned to a branch yet. Ask the owner to add you to one.",
  RETURNS_CLAIM_NO_FINANCIAL_YEAR: "There is no financial year set up for today. Ask the business owner to add it.",
  RETURNS_CLAIM_BRANCH_REQUIRED: "Choose the branch the claim is raised from.",
  RETURNS_CLAIM_BRANCH_INVALID: "Choose one of the branches you work at.",
  RETURNS_CLAIM_TYPE_INVALID: "Choose what the claim is for.",
  RETURNS_CLAIM_LINES_REQUIRED: "Add at least one batch to the claim.",
  RETURNS_CLAIM_ITEM_REQUIRED: "Choose the medicine.",
  RETURNS_CLAIM_ITEM_NOT_FOUND: "A medicine on the claim doesn't exist any more. Remove it and try again.",
  RETURNS_CLAIM_SUPPLIER_INACTIVE: "This supplier is not active, so you can't raise a claim on them.",
  PARTY_SUPPLIER_NOT_FOUND: "This supplier doesn't exist.",
  RETURNS_CLAIM_QTY_INVALID: "Enter a quantity above 0 and below 100000, with up to 3 decimals.",
  RETURNS_CLAIM_RATE_INVALID: "Enter a rate above 0 and below 1000000, with up to 4 decimals.",
  RETURNS_CLAIM_BATCH_INVALID: "Enter the batch number.",
  RETURNS_CLAIM_EXPIRY_REQUIRED: "Enter the expiry date.",
  RETURNS_CLAIM_DUPLICATE_BATCH: "This medicine with the same batch and expiry is already on the claim. Add its quantity to that line instead.",
  RETURNS_CLAIM_CREDIT_NO_INVALID: "Enter the credit note number.",
  RETURNS_CLAIM_CREDIT_DATE_INVALID: "Check the credit note date: not after today and not before the claim was raised.",
  RETURNS_CLAIM_CREDIT_AMOUNT_INVALID: "Enter an amount above 0, with up to 4 decimals.",
};
/** Codes whose server text names a limit or a medicine, so it is more useful than a generic line (all user-written). */
const SERVER_TEXT = new Set(["RETURNS_CLAIM_TOO_MANY_LINES", "RETURNS_CLAIM_REASON_INVALID", "RETURNS_STATUS_INVALID", "RETURNS_DATE_RANGE_INVALID", "RETURNS_CLAIM_NOTES_INVALID", "RETURNS_CLAIM_ITEM_INACTIVE", "RETURNS_SEARCH_TOO_SHORT"]);

export function claimErrorMessage(error: unknown, fallback: string): string {
  if (!isApiError(error)) return fallback;
  const known = MESSAGES[error.code];
  if (known) return known;
  if (SERVER_TEXT.has(error.code)) return problemMessage(error, fallback);
  // Codes shared by every screen (validation, network, 401/403/5xx) have their own friendly wording in problemMessage.
  return error.code.startsWith("HTTP_") || error.code === "NETWORK_ERROR" || error.code === "COMMON_VALIDATION_FAILED" ? problemMessage(error, fallback) : fallback;
}

const STALE = new Set(["COMMON_VERSION_CONFLICT", "RETURNS_CLAIM_NOT_SUBMITTABLE", "RETURNS_CLAIM_NOT_CANCELLABLE", "RETURNS_CLAIM_NOT_ANSWERABLE"]);
export const isClaimStale = (error: unknown) => isApiError(error) && STALE.has(error.code);
export const isClaimNumberSeriesMissing = (error: unknown) => isApiError(error) && error.code.startsWith("TENANCY_NUMBER_SERIES_");

/** The claim type for damaged stock: the code of the platform list's breakage option (the form only uses it if the API lists it). */
export const BREAKAGE_CLAIM_TYPE = "BREAKAGE";

/** One batch to start a claim with, carried in the address from Damage management; the form and the API check it all again. */
export type ClaimPrefill = { claimType: string; branchId: string; itemId: string; itemName: string; batchNo: string; expiryDate: string; qty: string; rate: string };

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const DAY = /^\d{4}-\d{2}-\d{2}$/;

export function claimFromBatchHref(p: ClaimPrefill): string {
  const q = new URLSearchParams({ type: p.claimType, branch: p.branchId, item: p.itemId, name: p.itemName, batch: p.batchNo, expiry: p.expiryDate, qty: p.qty });
  if (p.rate) q.set("rate", p.rate);
  return `${NEW_CLAIM_HREF}?${q.toString()}`;
}

/** Reads a prefill from the address; anything that does not look right means no prefill (the form simply opens empty). */
export function parseClaimPrefill(params: URLSearchParams): ClaimPrefill | null {
  const get = (k: string) => (params.get(k) ?? "").trim();
  const p: ClaimPrefill = { claimType: get("type"), branchId: get("branch"), itemId: get("item"), itemName: get("name"), batchNo: get("batch"), expiryDate: get("expiry"), qty: get("qty"), rate: get("rate") };
  const ok = UUID.test(p.itemId) && (!p.branchId || UUID.test(p.branchId)) && p.itemName.length > 0 && p.itemName.length <= 200 && p.batchNo.length > 0 && p.batchNo.length <= 60 && DAY.test(p.expiryDate) && CLAIM_QTY_PATTERN.test(p.qty) && (!p.rate || CLAIM_RATE_PATTERN.test(p.rate));
  return ok ? p : null;
}
