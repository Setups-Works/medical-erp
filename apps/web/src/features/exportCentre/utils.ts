import type { ExportJob } from "@marunthagam/api-client";

type Tint = "amber" | "green" | "slate" | "red" | "blue";

export const STATUS_LABEL: Record<string, string> = {
  PENDING_APPROVAL: "Waiting for approval",
  APPROVED: "Approved, ready to run",
  READY: "Ready",
  FAILED: "Failed",
  REJECTED: "Refused",
  CANCELLED: "Cancelled",
  EXPIRED: "Expired",
};
export const STATUS_TINT: Record<string, Tint> = { PENDING_APPROVAL: "amber", APPROVED: "blue", READY: "green", FAILED: "red", REJECTED: "red", CANCELLED: "slate", EXPIRED: "slate" };
export const CLASS_TINT: Record<string, Tint> = { PUBLIC: "slate", INTERNAL: "slate", CONFIDENTIAL: "blue", RESTRICTED_FINANCIAL: "amber", RESTRICTED_HEALTH: "red" };
export const PARAM_LABEL: Record<string, string> = { from: "From", to: "To", asOf: "As on", q: "Search", branchId: "Branch" };
export const WEEKDAYS = [["1", "Monday"], ["2", "Tuesday"], ["3", "Wednesday"], ["4", "Thursday"], ["5", "Friday"], ["6", "Saturday"], ["7", "Sunday"]] as const;

/** The filters of a job in words ("From 2026-06-01, To 2026-06-30"). */
export function filterText(job: Pick<ExportJob, "filters">): string {
  return Object.entries(job.filters ?? {}).map(([k, v]) => `${PARAM_LABEL[k] ?? k}: ${v}`).join(", ");
}
