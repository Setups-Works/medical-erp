import { isApiError } from "@meno/api-client";
import { problemMessage } from "@/lib/problem";

/** Permissions the page reads. The API checks every call again; these only decide what is shown. */
export const BILLING_VIEW = "compliance.prescription.view";
export const BILLING_LINK = "compliance.prescription.link";
export const BILLING_INVOICE_VIEW = "sales.invoice.view";

export const BILLING_MIN_SEARCH = 2;

/** Said in plain words on the page, because nothing here can stop a sale (counter billing is a later page). */
export const BILLING_NOT_BUILT_BANNER = "Counter billing is not built yet, so a sale is not stopped when a prescription is missing. This page links an existing sale to a prescription.";

/** What this page does not do, shown so nobody assumes it does. Each line waits for billing or for a confirmed rule. */
export const BILLING_NOT_BUILT: readonly string[] = [
  "Stopping a sale until a prescription is captured (needs counter billing).",
  "Finding Schedule H, H1 or X medicines on a sale (the schedule rules are not confirmed yet).",
  "Checking how long a prescription stays valid (the rule is not confirmed yet).",
  "Removing or changing a link. A link is final; correcting one needs a reversal, which is not built yet.",
];

const MESSAGES: Record<string, string> = {
  COMPLIANCE_PRESCRIPTION_NOT_FOUND: "This prescription wasn't found. Check the link or open it again from the prescription list.",
  COMPLIANCE_PRESCRIPTION_ALREADY_LINKED: "This prescription is already linked to another sale. It has been reloaded.",
  COMPLIANCE_INVOICE_NOT_FOUND: "That sale wasn't found, or it is not a posted sale of this pharmacy. Search again and choose another.",
  COMPLIANCE_INVOICE_BRANCH_MISMATCH: "That sale belongs to a different branch from the prescription. Choose a sale from the same branch.",
  COMMON_VERSION_CONFLICT: "Someone else changed this prescription just now. It has been reloaded; check it and try again.",
  COMMON_PERMISSION_DENIED: "You don't have permission to do this.",
};

/** A friendly sentence for a failed load or link; the API's own sentences are used for codes this page doesn't know. */
export function billingErrorMessage(error: unknown, fallback: string): string {
  if (isApiError(error) && MESSAGES[error.code]) return MESSAGES[error.code]!;
  return problemMessage(error, fallback);
}

export const isBillingNotFound = (error: unknown): boolean => isApiError(error) && (error.status === 404 || error.status === 400);
export const isBillingDenied = (error: unknown): boolean => isApiError(error) && error.status === 403;
