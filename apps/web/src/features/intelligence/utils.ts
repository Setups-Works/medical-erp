import type { IntelligenceCustomer, IntelligenceMedicine, IntelligenceRulesUsed } from "@marunthagam/api-client";
import { formatMoney, type Tint } from "@marunthagam/ui";

export const ALL = "ALL";

type Label = { label: string; tint: Tint };
export const CUSTOMER_FLAG: Record<string, Label> = {
  OVER_LIMIT: { label: "Over credit limit", tint: "red" },
  NEAR_LIMIT: { label: "Near credit limit", tint: "amber" },
  LAPSED: { label: "Stopped coming", tint: "red" },
  AT_RISK: { label: "May be leaving", tint: "amber" },
  DECLINING: { label: "Buying less", tint: "violet" },
};
export const REFILL_STATE: Record<string, Label> = {
  LATE: { label: "Late", tint: "red" },
  DUE: { label: "Due now", tint: "amber" },
  UPCOMING: { label: "Later", tint: "slate" },
  STOPPED: { label: "Stopped", tint: "violet" },
};
export const MEDICINE_FLAG: Record<string, Label> = {
  DEAD: { label: "Dead stock", tint: "red" },
  DECLINING: { label: "Selling less", tint: "violet" },
  SLOW: { label: "Slow", tint: "amber" },
};

const days = (n?: number | null) => `${n ?? 0} ${n === 1 ? "day" : "days"}`;

/** Why a customer is on the list, in words; the figures are the server's. */
export function customerReason(r: IntelligenceCustomer, rules?: IntelligenceRulesUsed): string {
  const parts: string[] = [];
  const flags = r.flags ?? [];
  if (flags.includes("OVER_LIMIT") || flags.includes("NEAR_LIMIT")) parts.push(`Owes ${formatMoney(r.outstanding ?? "0")} of a ${formatMoney(r.creditLimit ?? "0")} limit.`);
  if (flags.includes("LAPSED")) parts.push(`No bill for ${days(r.daysSince)}.`);
  if (flags.includes("AT_RISK")) parts.push(`Usually comes every ${days(r.usualGapDays)}, now away ${days(r.daysSince)}.`);
  if (flags.includes("DECLINING")) parts.push(`Spent ${(r.changePct ?? "").replace("-", "")}% less than in the ${rules?.compareDays ?? ""} days before.`);
  return parts.join(" ");
}

export function medicineReason(r: IntelligenceMedicine): string {
  if (r.flag === "DECLINING") return `Sold ${r.recent}, was ${r.previous} (${(r.changePct ?? "").replace("-", "")}% less).`;
  if (r.flag === "DEAD") return r.lastSale ? "Not sold for a long time." : "Never sold.";
  return "More on the shelf than it sells.";
}

/** Tab options with the server's counts beside them. */
export const flagOptions = (labels: Record<string, Label>, counts: Record<string, number | undefined> | undefined, hide: string[] = []) => [
  { value: ALL, label: "All" },
  ...Object.entries(labels).filter(([value]) => !hide.includes(value)).map(([value, l]) => ({ value, label: counts?.[value] == null ? l.label : `${l.label} ${counts[value]}` })),
];
