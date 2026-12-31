import type { InvoiceCheck } from "@marunthagam/api-client";

export type ValidationView = "INVOICES" | "MASTERS";
export type StatusChoice = "OPEN" | "DRAFT" | "POSTED" | "REVERSED";
export type OutcomeChoice = "ALL" | "ERRORS" | "WARNINGS" | "CLEAN";
export type Tint = "green" | "amber" | "red" | "slate";

/** The first day of the month of an ISO date: the default From, so the check opens on this month so far. */
export function monthStart(today: string): string {
  return `${today.slice(0, 8)}01`;
}

/** What one invoice's check came to, for the badge: errors win over warnings. */
export function outcomeBadge(c: Pick<InvoiceCheck, "errorCount" | "warningCount">): { tint: Tint; label: string } {
  const errors = c.errorCount ?? 0;
  const warnings = c.warningCount ?? 0;
  if (errors > 0) return { tint: "red", label: errors === 1 ? "1 error" : `${errors} errors` };
  if (warnings > 0) return { tint: "amber", label: warnings === 1 ? "1 warning" : `${warnings} warnings` };
  return { tint: "green", label: "OK" };
}

const SUPPLY: Record<string, string> = { INTRA_STATE: "Same state", INTER_STATE: "Other state", UNKNOWN: "State unknown" };

/** Same state = CGST + SGST, other state = IGST (CALCULATIONS.md section 4). */
export function supplyLabel(type: string | undefined): string {
  return (type ? SUPPLY[type] : undefined) ?? "State unknown";
}

const STATUS: Record<string, { tint: Tint; label: string }> = {
  DRAFT: { tint: "slate", label: "Draft" },
  POSTED: { tint: "green", label: "Posted" },
  REVERSED: { tint: "amber", label: "Reversed" },
};

export function statusBadge(status: string | undefined): { tint: Tint; label: string } {
  return (status ? STATUS[status] : undefined) ?? { tint: "slate", label: status ?? "" };
}

/** The first issue, shown in the row so the list says what is wrong without opening the invoice. */
export function firstIssue(c: Pick<InvoiceCheck, "issues">): string {
  return c.issues?.[0]?.message ?? "";
}

/** "+2 more" after the first issue when there are others. */
export function moreIssues(c: Pick<InvoiceCheck, "issues">): string {
  const n = (c.issues?.length ?? 0) - 1;
  return n > 0 ? `+${n} more` : "";
}

/** The API's filter problems are about the filters, never a reason to hide the screen. */
export function isValidationFilterProblem(code: string | undefined): boolean {
  return code === "TAX_VALIDATION_RANGE_INVALID" || code === "TAX_VALIDATION_STATUS_INVALID" || code === "TAX_VALIDATION_OUTCOME_INVALID" || code === "TAX_VALIDATION_TOO_MANY";
}

/** A rate charged that differs from the one the HSN masters give; both are "7.50" style strings from the API. */
export function rateDiffers(charged: string | undefined, expected: string | undefined | null): boolean {
  return Boolean(expected) && charged !== expected;
}

const PARTY_TYPE: Record<string, string> = { SUPPLIER: "Supplier", CUSTOMER: "Customer", RETAILER: "Retailer" };

export function partyTypeLabel(type: string | undefined): string {
  return (type ? PARTY_TYPE[type] : undefined) ?? type ?? "";
}
