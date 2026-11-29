import { addDays, format, parseISO } from "date-fns";
import type { Tint } from "@meno/ui";

/** The value the filter selects use for "no filter" (Radix Select can't hold an empty value). */
export const ANY = "ANY";

/**
 * The person's local days (yyyy-MM-dd, both inclusive) as the API's instants: `from` at the start of the first day,
 * `to` at the start of the day after the last one (the API treats `to` as exclusive).
 */
export function dayRange(fromDay: string, toDay: string): { from?: string; to?: string } {
  return {
    from: fromDay ? parseISO(fromDay).toISOString() : undefined,
    to: toDay ? addDays(parseISO(toDay), 1).toISOString() : undefined,
  };
}

/** 29 Nov 2026 · 02:15 pm (DESIGN_LANGUAGE §8: dates dd MMM yyyy, times hh:mm a). */
export function formatDateTime(iso: string | undefined): string {
  if (!iso) return "";
  return format(parseISO(iso), "dd MMM yyyy · hh:mm a").replace(/AM$/, "am").replace(/PM$/, "pm");
}

/** Words that are always written in capitals (Indian business identifiers). */
const ACRONYMS = new Set(["pan", "gstin", "gst", "pin", "fssai", "hsn", "ifsc", "ip", "fy"]);

/** "legalName" / "booksStartDate" / "near_expiry_days" / "pan" → "Legal name" / "Books start date" / "Near expiry days" / "PAN". */
export function humanizeKey(key: string): string {
  const words = key
    .replace(/[._-]+/g, " ")
    .replace(/([a-z0-9])([A-Z])/g, "$1 $2")
    .trim()
    .toLowerCase()
    .split(/\s+/)
    .map((w) => (ACRONYMS.has(w) ? w.toUpperCase() : w));
  const text = words.join(" ");
  return text ? text[0]!.toUpperCase() + text.slice(1) : key;
}

/** A stored value in words: lists joined, yes / no, a dash for nothing; nested objects as compact JSON. */
export function formatValue(value: unknown): string {
  if (value === null || value === undefined || value === "") return "—";
  if (typeof value === "boolean") return value ? "Yes" : "No";
  if (Array.isArray(value)) return value.length === 0 ? "—" : value.map(formatValue).join(", ");
  if (typeof value === "object") return JSON.stringify(value);
  return String(value);
}

export type ChangeRow = { key: string; label: string; before: string; after: string; changed: boolean };

/**
 * Every field in before or after, in the order they first appear, with whether it changed. An entry with only
 * `after` (something created) has every field "changed".
 */
export function changeRows(before: Record<string, unknown> | undefined | null, after: Record<string, unknown> | undefined | null): ChangeRow[] {
  const keys = [...new Set([...Object.keys(before ?? {}), ...Object.keys(after ?? {})])];
  return keys.map((key) => {
    const b = formatValue(before?.[key]);
    const a = formatValue(after?.[key]);
    return { key, label: humanizeKey(key), before: before ? b : "", after: after ? a : "", changed: b !== a };
  });
}

/** Tint per kind of action, so removals and sign-ins stand out; the label always says it in words too. */
export function actionTint(action: string | undefined): Tint {
  switch (action) {
    case "CREATE":
    case "INVITE":
    case "ACCEPT":
    case "GRANT":
    case "REACTIVATE":
    case "GO_LIVE":
      return "green";
    case "DEACTIVATE":
    case "REVOKE":
    case "ARCHIVE":
      return "red";
    case "SIGN_IN":
    case "SIGN_OUT_ALL":
    case "PASSWORD_RESET":
      return "blue";
    default:
      return "slate";
  }
}

/** "Showing 51–100 of 312" for the page envelope. */
export function rangeLabel(page: number, size: number, total: number): string {
  if (total === 0) return "No entries";
  const first = page * size + 1;
  const last = Math.min(total, (page + 1) * size);
  return `Showing ${first}–${last} of ${total}`;
}
