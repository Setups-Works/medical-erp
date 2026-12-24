import type { AdvanceTaxInstalment } from "@marunthagam/api-client";
import { d } from "@marunthagam/billing-engine";
import type { Tint } from "@marunthagam/ui";

export const taxYearLabel = (start: number) => `${start}-${String((start + 1) % 100).padStart(2, "0")}`;

export const taxYears = (first: number, current: number) => Array.from({ length: current - first + 1 }, (_, i) => current - i);

/** Change against the same days a year before; null when there is nothing to compare with. */
export function change(now?: string, before?: string): string | null {
  if (now === undefined || before === undefined || d(before).lte(0)) return null;
  const percent = d(now).minus(before).div(before).times(100).toDecimalPlaces(1);
  return percent.isZero() ? "No change from a year before" : `${percent.abs().toString()}% ${percent.gt(0) ? "more" : "less"} than a year before`;
}

export function instalmentStatus(status?: string): { label: string; tint: Tint } | null {
  switch (status) {
    case "PAID":
      return { label: "Paid", tint: "green" };
    case "PAID_LATE":
      return { label: "Paid late", tint: "slate" };
    case "OVERDUE":
      return { label: "Date passed", tint: "red" };
    case "DUE":
      return { label: "To pay", tint: "amber" };
    default:
      return null;
  }
}

/** What the person has to know first: a date already missed, else the next one with something to pay. */
export function nextToPay(instalments: readonly AdvanceTaxInstalment[]): AdvanceTaxInstalment | undefined {
  // Each amount already includes the missed ones before it, so the latest missed date says it all.
  return instalments.filter((i) => i.status === "OVERDUE").at(-1) ?? instalments.find((i) => i.status === "DUE");
}
