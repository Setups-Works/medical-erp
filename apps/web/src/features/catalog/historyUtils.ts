import { format, parseISO } from "date-fns";
import { FIELD_LABELS, valueText } from "./utils";

/** One change to a medicine as GET /items/{id}/history sends it (only the changed values are in before / after). */
export type HistoryEntry = {
  id?: string;
  at?: string;
  userName?: string;
  action?: string;
  actionLabel?: string;
  summary?: string;
  before?: Record<string, unknown> | null;
  after?: Record<string, unknown> | null;
};

/** How many changes the page asks for (the API's largest page); a full page means older changes exist. */
export const HISTORY_LIMIT = 100;

/** Where to open a medicine's full history (static export: the id is a query parameter, ADR-0003). */
export const itemHistoryHref = (id: string) => `/masters/items/history/?id=${encodeURIComponent(id)}`;

export type DayGroup = { day: string; entries: HistoryEntry[] };

/** The person's local day (yyyy-MM-dd) of an instant; "" when there is none. */
export function localDay(at: string | undefined): string {
  return at ? format(parseISO(at), "yyyy-MM-dd") : "";
}

/** Entries (newest first, as sent) split into one group per local day, keeping the order. */
export function groupByDay(entries: HistoryEntry[]): DayGroup[] {
  const groups: DayGroup[] = [];
  for (const e of entries) {
    const day = localDay(e.at);
    const last = groups[groups.length - 1];
    if (last && last.day === day) last.entries.push(e);
    else groups.push({ day, entries: [e] });
  }
  return groups;
}

/** "Sunday, 29 Nov 2026" (DESIGN_LANGUAGE §8 date plus the weekday). */
export function dayHeading(day: string): string {
  return day ? format(parseISO(day), "EEEE, dd MMM yyyy") : "Date not recorded";
}

/** "02:15 pm" (DESIGN_LANGUAGE §8). */
export function timeText(at: string | undefined): string {
  return at ? format(parseISO(at), "hh:mm a").replace(/AM$/, "am").replace(/PM$/, "pm") : "";
}

/** "legalName" / "near_expiry_days" → "Legal name": the fallback for a value name this screen has no words for. */
export function fieldLabel(key: string): string {
  const known = FIELD_LABELS[key];
  if (known) return known;
  const words = key
    .replace(/[._-]+/g, " ")
    .replace(/([a-z0-9])([A-Z])/g, "$1 $2")
    .trim()
    .toLowerCase();
  return words ? words[0]!.toUpperCase() + words.slice(1) : key;
}

/** A value in words. A list is joined; a nested record is never printed as JSON. */
function shown(key: string, v: unknown): string {
  if (Array.isArray(v)) return v.length ? v.map((x) => valueText(key, x)).join(", ") : "empty";
  if (v !== null && typeof v === "object") return "Updated";
  return valueText(key, v);
}

export type ChangeRow = { key: string; label: string; before: string; after: string };

/** One row per changed value, in the order the entry lists them: the field in words, then what it was and what it became. */
export function beforeAfterRows(before: Record<string, unknown> | null | undefined, after: Record<string, unknown> | null | undefined): ChangeRow[] {
  const keys = [...new Set([...Object.keys(after ?? {}), ...Object.keys(before ?? {})])];
  return keys.map((key) => ({ key, label: fieldLabel(key), before: shown(key, before?.[key]), after: shown(key, after?.[key]) }));
}
