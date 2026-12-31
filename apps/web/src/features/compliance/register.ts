import { formatDateLong } from "@marunthagam/ui";

/** Labels for the closed access-purpose codes the API sends (the codes themselves come from /options). */
export const PURPOSE_LABELS: Record<string, string> = {
  DISPENSING: "Dispensing",
  CUSTOMER_REQUEST: "Customer request",
  LEGAL_INSPECTION: "Legal inspection",
  PHARMACY_AUDIT: "Pharmacy audit",
  OTHER: "Other",
};

export const purposeLabel = (code: string) => PURPOSE_LABELS[code] ?? code;

/** Rows per page the person may choose; the API's own maximum is applied on top (options.limits.maxPageSize). */
export const REGISTER_PAGE_SIZES = [25, 50, 100] as const;

/** A date for the table, or a dash when the entry has none. */
export const registerDate = (value?: string | null) => (value ? formatDateLong(value) : "—");

/** The line printed under the heading: what the register shows, for a page that is read on paper. */
export function printSubtitle(scheduleLabel: string, from: string, to: string, branch: string | undefined): string {
  const period = from || to ? `${from ? formatDateLong(from) : "start"} to ${to ? formatDateLong(to) : "today"}` : "all dates";
  return [scheduleLabel, period, branch ?? "all branches"].join(" · ");
}
