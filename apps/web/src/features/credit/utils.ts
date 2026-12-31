import type { Tint } from "@marunthagam/ui";
import { formatMoney } from "@marunthagam/ui";

/** Reading the list, history and overrides is the outstanding view permission; the other two are this page's own. */
export const CREDIT_VIEW = "party.outstanding.view";
export const CREDIT_MANAGE = "party.credit.manage";
export const CREDIT_OVERRIDE = "credit.override.grant";
export const ALL = "ALL";

export type CreditStatus = "OK" | "NEAR_LIMIT" | "OVER_LIMIT" | "OVERDUE" | "NO_LIMIT";

const STATUS_WORDS: Record<CreditStatus, { label: string; tint: Tint }> = {
  OK: { label: "OK", tint: "green" },
  NEAR_LIMIT: { label: "Near limit", tint: "amber" },
  OVER_LIMIT: { label: "Over limit", tint: "red" },
  OVERDUE: { label: "Overdue", tint: "red" },
  NO_LIMIT: { label: "No limit", tint: "slate" },
};

export function statusBadge(status: string | null | undefined): { label: string; tint: Tint } {
  return STATUS_WORDS[status as CreditStatus] ?? { label: "Unknown", tint: "slate" };
}

export const STATUS_ORDER = Object.keys(STATUS_WORDS) as CreditStatus[];

export function parseStatus(raw: string | null | undefined): CreditStatus | undefined {
  return STATUS_ORDER.includes(raw as CreditStatus) ? (raw as CreditStatus) : undefined;
}

/** The "valid for" choices of an override, in hours, never beyond what the API allows (meno.credit.override-max-hours). */
const HOURS = [1, 4, 8, 24, 72];
export function hourChoices(maxHours: number | null | undefined): { value: string; label: string }[] {
  const max = maxHours && maxHours > 0 ? maxHours : 24;
  const list = HOURS.filter((h) => h <= max);
  if (!list.includes(max) && max < 24 * 30) list.push(max);
  return list.map((h) => ({ value: String(h), label: h === 1 ? "1 hour" : h % 24 === 0 && h > 24 ? `${h / 24} days` : h === 24 ? "1 day (24 hours)" : `${h} hours` }));
}

/** Width of the use bar, 0 to 100. Display only: the percentage text itself comes from the API. */
export function barWidth(pct: string | null | undefined): number {
  const n = Number(pct);
  return Number.isFinite(n) ? Math.max(0, Math.min(100, n)) : 0;
}

/** "45%" from the API's "45.00", "45.5%" from "45.50", "" when there is no percentage (no limit, or a limit of 0). */
export function pctText(pct: string | null | undefined): string {
  if (pct == null || pct === "") return "";
  const trimmed = pct.endsWith(".00") ? pct.slice(0, -3) : pct.endsWith("0") && pct.includes(".") ? pct.slice(0, -1) : pct;
  return `${trimmed}%`;
}

/** "1000.0000" -> "1000", "2500.5000" -> "2500.5": text work only, for the limit box. */
export function moneyInput(v: string | null | undefined): string {
  if (!v) return "";
  if (!v.includes(".")) return v;
  // A loop, not /0+$/: that regex backtracks badly on long runs of zeros (CodeQL js/polynomial-redos).
  let end = v.length;
  while (end > 0 && v[end - 1] === "0") end--;
  if (end > 0 && v[end - 1] === ".") end--;
  return v.slice(0, end);
}

/** "30 days" / "1 day"; "" when none is set. */
export function daysText(days: number | null | undefined): string {
  if (days == null) return "";
  return days === 1 ? "1 day" : `${days} days`;
}

/** "45 days old" for the oldest open invoice, "" when none is open. */
export function ageText(age: number | null | undefined): string {
  if (age == null) return "";
  return age === 0 ? "Today" : age === 1 ? "1 day old" : `${age} days old`;
}

type HistoryLike = { kind?: string; oldLimit?: string | null; newLimit?: string | null; oldDays?: number | null; newDays?: number | null; oldMaxOpenBills?: number | null; newMaxOpenBills?: number | null; oldMaxBillAgeDays?: number | null; newMaxBillAgeDays?: number | null; amount?: string | null; summary?: string };

const limitWord = (v: string | null | undefined) => (v == null ? "no limit" : formatMoney(v));
const daysWord = (v: number | null | undefined) => (v == null ? "none" : daysText(v));

/** One plain line per history entry. */
export function historyLine(e: HistoryLike): string {
  switch (e.kind) {
    case "TERMS_CHANGED":
      return [
        `Limit ${limitWord(e.oldLimit)} to ${limitWord(e.newLimit)}; credit days ${daysWord(e.oldDays)} to ${daysWord(e.newDays)}`,
        e.oldMaxOpenBills === e.newMaxOpenBills ? "" : `open bills ${e.oldMaxOpenBills ?? "not checked"} to ${e.newMaxOpenBills ?? "not checked"}`,
        e.oldMaxBillAgeDays === e.newMaxBillAgeDays ? "" : `bill age ${daysWord(e.oldMaxBillAgeDays)} to ${daysWord(e.newMaxBillAgeDays)}`,
      ].filter(Boolean).join("; ");
    case "OVERRIDE_GRANTED":
      return `Allowed one bill of up to ${formatMoney(e.amount)} above the limit`;
    case "OVERRIDE_REVOKED":
      return `Took back the override of ${formatMoney(e.amount)}`;
    case "OVERRIDE_USED":
      return `A bill went above the limit on the override of ${formatMoney(e.amount)}`;
    default:
      return e.summary ?? "";
  }
}

export const OVERRIDE_NOTE = "An override lets one bill past the credit rules, once, up to the amount and until the time you choose. It never lifts stock, prescription or licence rules.";
