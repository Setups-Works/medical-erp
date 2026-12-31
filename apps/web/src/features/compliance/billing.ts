import { isApiError } from "@marunthagam/api-client";
import { problemMessage } from "@/lib/problem";

/** Permissions the page reads. The API checks every call again; these only decide what is shown. */
export const BILLING_VIEW = "compliance.prescription.view";
export const BILLING_LINK = "compliance.prescription.link";
export const BILLING_INVOICE_VIEW = "sales.invoice.view";

export const BILLING_MIN_SEARCH = 2;

/** Said in plain words on the page, because nothing here can stop a sale (counter billing is a later page). */
export const BILLING_NOT_BUILT_BANNER = "The billing counter asks for a prescription where one is needed. Bill this prescription at the counter, or link a sale that was already made.";

/** What a person should know before linking. */
export const BILLING_NOT_BUILT: readonly string[] = [
  "An old prescription is not refused you turn that on in Settings, because the Drugs Rules do not state a period.",
  "Linked to the wrong bill? The owner, a pharmacist or the branch manager can take the link off with a reason. The old link stays in the history.",
];

/** Said by the gate's own `problem` text; these are only the codes the screen knows how to word if the API sends none. */
export const GATE_SETTINGS_HINT = "Medicines whose prescription rule is not confirmed are never blocked. Confirm each schedule's rule on the Drug classification page.";

const MESSAGES: Record<string, string> = {
  COMPLIANCE_PRESCRIPTION_NOT_FOUND: "This prescription wasn't found. Check the link or open it again from the prescription list.",
  COMPLIANCE_PRESCRIPTION_ALREADY_LINKED: "This prescription is already linked to another sale. It has been reloaded.",
  COMPLIANCE_INVOICE_NOT_FOUND: "That sale wasn't found, or it is not a posted sale of this pharmacy. Search again and choose another.",
  COMPLIANCE_INVOICE_BRANCH_MISMATCH: "That sale belongs to a different branch from the prescription. Choose a sale from the same branch.",
  COMPLIANCE_PRESCRIPTION_NOT_LINKED: "This prescription is not linked to a sale any more. It has been reloaded.",
  COMPLIANCE_PRESCRIPTION_LINK_PERMANENT: "This record was written by the sale itself, so it stays with that sale.",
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
