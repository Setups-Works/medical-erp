import { isApiError, type GstRegistration, type RateChangeLine, type RateChangeRequest, type HsnRateEndDateRequest, type NewHsnRateRequest, type NewTaxRateRequest, type TaxRate, type TaxRateEndDateRequest } from "@marunthagam/api-client";
import { formatDate, type Tint } from "@marunthagam/ui";
import type { EndDateForm, HsnRateForm, HsnRateValues, RateChangeForm, RateChangeValues, TaxRateForm, TaxRateValues } from "@marunthagam/validation";

/** The "All" choice of a filter (Radix Select can't hold an empty value). */
export const ANY = "ANY";

export const MIN_HSN_SEARCH = 2;
/** Same wording as the API (TaxRules.period). */
export const PERIOD_MESSAGE = "The end date can't be before the start date.";
export const SAVED_RATE_HINT = "A saved rate can't be edited. End it with a date, then add a new one.";

/** Today as yyyy-MM-dd in the person's own calendar; `now` is injectable for tests. */
export function todayIso(now: Date = new Date()): string {
  const p = (n: number) => String(n).padStart(2, "0");
  return `${now.getFullYear()}-${p(now.getMonth() + 1)}-${p(now.getDate())}`;
}

type Period = { validFrom?: string; validTo?: string };
export type RateState = "ACTIVE" | "ENDED" | "UPCOMING";

/** In force today, ended before today, or starting later. ISO dates compare correctly as text. */
export function rateState({ validFrom, validTo }: Period, today: string): RateState {
  if (validFrom && validFrom > today) return "UPCOMING";
  if (validTo && validTo < today) return "ENDED";
  return "ACTIVE";
}

/** Words (never colour alone) plus a tint for the status badge. */
export function stateBadge(state: RateState): { label: string; tint: Tint } {
  if (state === "ACTIVE") return { label: "Active", tint: "green" };
  if (state === "ENDED") return { label: "Ended", tint: "slate" };
  return { label: "Starts later", tint: "blue" };
}

/** "01 Apr 2026 – 31 Mar 2027", or "… – until further notice" while no end date is set. */
export function periodText({ validFrom, validTo }: Period): string {
  return `${formatDate(validFrom)} – ${validTo ? formatDate(validTo) : "until further notice"}`;
}

/** A percentage string from the API, shown as it came ("7.50" → "7.50%"). Never converted to a number. */
export const percentText = (value: string | undefined): string => (value === undefined || value === "" ? "—" : `${value}%`);

/** "7.50% + 0.00% cess, from 01 Apr 2026": how a rate is named in pickers. */
export function rateLabel(rate: Pick<TaxRate, "rate" | "cess" | "validFrom">): string {
  return `${percentText(rate.rate)} + ${percentText(rate.cess ?? "0.00")} cess, from ${formatDate(rate.validFrom)}`;
}

/** "In use by 3 HSN codes", "In use by 1 HSN code", "Not used yet". */
export function inUseText(count: number | undefined): string {
  const n = count ?? 0;
  return n === 0 ? "Not used yet" : `In use by ${n} HSN ${n === 1 ? "code" : "codes"}`;
}

/** The status filter's value as the API's `active` flag; "All" sends nothing. */
export type StatusFilter = "ACTIVE" | "NOT_ACTIVE" | "ALL";
export const activeParam = (s: StatusFilter): boolean | undefined => (s === "ALL" ? undefined : s === "ACTIVE");

/** HSN search text: 2 to 8 digits, otherwise no search is sent (the API refuses anything else). */
export function hsnSearchTerm(raw: string): string | undefined {
  const v = raw.trim();
  return /^\d{2,8}$/.test(v) ? v : undefined;
}

/** "Name (33)": the state the API names, with its code. */
export function stateText(r: Pick<GstRegistration, "stateName" | "stateCode">): string {
  return [r.stateName, r.stateCode && `(${r.stateCode})`].filter(Boolean).join(" ");
}

/** Legal name, with the trade name after it when it is a different name. */
export function registrationName(r: Pick<GstRegistration, "legalName" | "tradeName">): { legal: string; trade?: string } {
  const legal = r.legalName ?? "";
  const trade = r.tradeName?.trim();
  return trade && trade.toLowerCase() !== legal.toLowerCase() ? { legal, trade } : { legal };
}

// ---------------------------------------------------------------- forms <-> requests

export const emptyTaxRateForm: TaxRateForm = { rate: "", cess: "", validFrom: "", validTo: "" };
export const emptyHsnRateForm: HsnRateForm = { hsn: "", taxRateId: "", validFrom: "", validTo: "" };

export function formToNewTaxRateRequest(v: TaxRateValues): NewTaxRateRequest {
  return { rate: v.rate, cess: v.cess, validFrom: v.validFrom, ...(v.validTo ? { validTo: v.validTo } : {}) };
}

export function formToNewHsnRateRequest(v: HsnRateValues): NewHsnRateRequest {
  return { hsn: v.hsn, taxRateId: v.taxRateId, validFrom: v.validFrom, ...(v.validTo ? { validTo: v.validTo } : {}) };
}

export const formToEndDateRequest = (v: EndDateForm): TaxRateEndDateRequest & HsnRateEndDateRequest => ({ validTo: v.validTo });

/** The end date must not be before the row's own start: the one check the page makes for the end-date form. */
export const endBeforeStart = (validFrom: string | undefined, validTo: string): boolean => Boolean(validFrom) && validTo < (validFrom ?? "");

// ---------------------------------------------------------------- API errors

/** Which form field the API's problem names (`field` on TAX_… errors), when it is one the form has. */
export function problemField<T extends string>(error: unknown, fields: readonly T[]): T | null {
  if (!isApiError(error)) return null;
  const f = error.problem.field;
  return typeof f === "string" && (fields as readonly string[]).includes(f) ? (f as T) : null;
}

// ---------------------------------------------------------------- GST rate changes (GST-15)

export type RateChangeStatus = NonNullable<RateChangeLine["status"]>;

/** Words for what a change does to one HSN (never colour alone). Only "Will change" and "New rate" can be applied. */
const CHANGE_STATUS: Record<RateChangeStatus, { label: string; tint: Tint; hint: string }> = {
  CHANGE: { label: "Will change", tint: "blue", hint: "Its current rate ends the day before." },
  NEW: { label: "New rate", tint: "green", hint: "It has no rate on that day yet." },
  SAME: { label: "Already this rate", tint: "slate", hint: "Remove it: nothing would change." },
  LATER_RATE: { label: "Has a later rate", tint: "amber", hint: "A rate already starts on or after this date. End or remove it first." },
};

export function changeStatusBadge(status: string | undefined): { label: string; tint: Tint; hint: string } {
  return CHANGE_STATUS[status as RateChangeStatus] ?? { label: "Unknown", tint: "slate", hint: "" };
}

export const canApply = (status: string | undefined): boolean => status === "CHANGE" || status === "NEW";

/** The HSNs of a preview that can't take the change (to remove them from the list in one go). */
export const refusedHsns = (lines: readonly RateChangeLine[] | undefined): string[] => (lines ?? []).filter((l) => !canApply(l.status)).map((l) => l.hsn ?? "");

/** "5.00% → 18.00%", "No rate → 18.00%"; cess shown only when there is one. */
export function rateMoveText(oldRate: string | undefined, oldCess: string | undefined, rate: string | undefined, cess: string | undefined): string {
  const named = (r: string | undefined, c: string | undefined) => (r === undefined ? "No rate" : `${percentText(r)}${c && c !== "0.00" ? ` + ${percentText(c)} cess` : ""}`);
  return `${named(oldRate, oldCess)} → ${named(rate, cess)}`;
}

export const emptyRateChangeForm = (today: string): RateChangeForm => ({ hsnText: "", taxRateId: "", effectiveFrom: today, notes: "" });

export function formToRateChangeRequest(v: RateChangeValues): RateChangeRequest {
  return { hsns: v.hsns, taxRateId: v.taxRateId, effectiveFrom: v.effectiveFrom, ...(v.notes ? { notes: v.notes } : {}) };
}

/** "3 HSN codes", "1 HSN code". */
export const hsnCountText = (n: number | undefined): string => `${n ?? 0} HSN ${(n ?? 0) === 1 ? "code" : "codes"}`;
