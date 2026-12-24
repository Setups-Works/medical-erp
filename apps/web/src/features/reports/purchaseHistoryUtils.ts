import type { PurchaseReportInvoiceRow } from "@marunthagam/api-client";

export type HistoryView = "INVOICES" | "ITEMS" | "SUPPLIERS";
export type HistoryStatus = "ALL" | "POSTED" | "REVERSED";

/** The Branch column only helps when the page holds invoices from more than one branch. */
export function showBranchColumn(rows: readonly PurchaseReportInvoiceRow[]): boolean {
  return new Set(rows.map((r) => r.branchName ?? "")).size > 1;
}

/** The API's two range / status problems are about the filters, never a reason to hide the screen. */
export function isHistoryFilterProblem(code: string | undefined): boolean {
  return code === "REPORTING_RANGE_INVALID" || code === "REPORTING_STATUS_INVALID" || code === "REPORTING_SEARCH_TOO_SHORT";
}
