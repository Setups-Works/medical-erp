import type { RestrictedAlertRow, RestrictedAlertWarning } from "@marunthagam/api-client";
import type { Tint } from "@marunthagam/ui";
import { restrictedAlertFilter, type RestrictedAlertFilter } from "@marunthagam/validation";
import type { AlertFilter } from "./queries";

export const ALERT_PAGE_SIZE = 25;
/** The value of the schedule select for "every schedule" (a select cannot hold an empty value). */
export const ALL_SCHEDULES = "ALL";

/**
 * The filter as the API takes it, and the text to show when the search is not usable yet. A search under the minimum
 * is left out of the query (the API would refuse it) and explained to the person instead.
 */
export function filterToQuery(raw: RestrictedAlertFilter): { query: AlertFilter; searchMessage: string | null } {
  const parsed = restrictedAlertFilter.safeParse({ ...raw, schedule: raw.schedule === ALL_SCHEDULES ? "" : raw.schedule });
  if (!parsed.success) {
    const searchIssue = parsed.error.issues.find((i) => i.path[0] === "q");
    return { query: { onlyBanned: raw.onlyBanned || undefined }, searchMessage: searchIssue?.message ?? null };
  }
  const v = parsed.data;
  return { query: { q: v.q || undefined, schedule: v.schedule || undefined, onlyBanned: v.onlyBanned || undefined }, searchMessage: null };
}

export type Chip = { key: string; label: string; tint: Tint; title: string };

const SHORT: Record<string, string> = { PRESCRIPTION_REQUIRED: "prescription", REGISTER_REQUIRED: "register", RETENTION: "record keeping" };

const years = (n: number) => `${n} ${n === 1 ? "year" : "years"}`;

function chipFor(w: RestrictedAlertWarning): Chip | null {
  const key = w.key ?? "";
  const title = w.text ?? "";
  if (w.status === "REQUIRED") {
    if (key === "PRESCRIPTION_REQUIRED") return { key, label: "Prescription required", tint: "amber", title };
    if (key === "REGISTER_REQUIRED") return { key, label: "Register required", tint: "blue", title };
    if (key === "RETENTION") return { key, label: `Keep records ${years(w.years ?? 0)}`, tint: "violet", title };
  }
  if (w.status === "NOT_REQUIRED") {
    if (key === "PRESCRIPTION_REQUIRED") return { key, label: "No prescription needed", tint: "slate", title };
    if (key === "REGISTER_REQUIRED") return { key, label: "No register entry needed", tint: "slate", title };
    if (key === "RETENTION") return { key, label: "No retention period", tint: "slate", title };
  }
  return null;
}

/** The chips for one medicine: what the pharmacy recorded as steps, then one "not confirmed yet" chip naming what is missing. */
export function alertChips(row: RestrictedAlertRow): Chip[] {
  const warnings = row.warnings ?? [];
  const chips = warnings.map(chipFor).filter((c): c is Chip => c !== null);
  const missing = warnings.filter((w) => w.status === "NOT_CONFIRMED");
  if (missing.length > 0) {
    const names = missing.map((w) => SHORT[w.key ?? ""] ?? "rule").join(", ");
    chips.push({
      key: "NOT_CONFIRMED",
      label: `Not confirmed yet: ${names}`,
      tint: "slate",
      title: "Your pharmacy has not recorded this in Drug classification, so the counter would not know what to ask for.",
    });
  }
  return chips;
}

/** "Generic · Tablet · strip of 15", whatever is known. */
export const medicineDetail = (row: RestrictedAlertRow) => [row.genericName, row.dosageForm, row.packLabel].filter(Boolean).join(" · ");

export const bannedLabel = (kind: string | undefined) => (kind === "RECALLED" ? "Recalled" : "Banned");
