import type { NewNumberSeriesRequest, NumberSeries, NumberSeriesUpdateRequest } from "@marunthagam/api-client";
import type { Tint } from "@marunthagam/ui";
import { SERIES_MAX_LENGTH, type NumberSeriesForm } from "@marunthagam/validation";

type RoleFlags = { custom?: boolean; customised?: boolean; locked?: boolean };

/** Where a role comes from and whether it was changed, in words (never colour alone, DESIGN_LANGUAGE §4). */
export function roleBadges(r: RoleFlags): { label: string; tint: Tint }[] {
  if (r.locked) return [{ label: "Every permission", tint: "slate" }];
  if (r.custom) return [{ label: "Your role", tint: "violet" }];
  return r.customised ? [{ label: "Marunthagam default", tint: "slate" }, { label: "Changed", tint: "amber" }] : [{ label: "Marunthagam default", tint: "slate" }];
}

/** "3 people", "1 person · 1 deactivated", "Nobody yet". */
export function peopleCount(active = 0, total = 0): string {
  if (total === 0) return "Nobody yet";
  const base = `${active} ${active === 1 ? "person" : "people"}`;
  const inactive = total - active;
  return inactive > 0 ? `${base} · ${inactive} deactivated` : base;
}

/** Adds or removes `code`, keeping the list sorted so dirty checks compare like with like. */
export function toggle(list: readonly string[], code: string, on: boolean): string[] {
  const next = new Set(list);
  if (on) next.add(code);
  else next.delete(code);
  return [...next].sort();
}

/** True when two permission lists hold the same codes. */
export const sameSet = (a: readonly string[], b: readonly string[]): boolean => a.length === b.length && a.every((c) => b.includes(c));

type Catalogue = { modules?: { code?: string; label?: string; permissions?: { code?: string; description?: string; roleCodes?: string[] }[] }[] };

/** Modules with only the permissions whose description or code contains `q` (case-insensitive); empty modules go. */
export function filterCatalogue<T extends Catalogue>(catalogue: T, q: string): NonNullable<T["modules"]> {
  const needle = q.trim().toLowerCase();
  const modules = (catalogue.modules ?? []) as NonNullable<T["modules"]>;
  if (!needle) return modules;
  return modules
    .map((m) => ({ ...m, permissions: (m.permissions ?? []).filter((p) => `${p.description ?? ""} ${p.code ?? ""}`.toLowerCase().includes(needle)) }))
    .filter((m) => m.permissions.length > 0) as NonNullable<T["modules"]>;
}

// ---------------------------------------------------------------- number series (PLT-05)

/** The "All" choice of a filter (Radix Select can't hold an empty value). */
export const ANY = "ANY";

/** "2026-27" → "26-27", the way a number prints it; any other label is kept as it is. */
export function fyShort(label: string | undefined): string {
  const m = /^(\d{2})(\d{2})-(\d{2})$/.exec((label ?? "").trim());
  return m ? `${m[2]}-${m[3]}` : (label ?? "").trim();
}

type PreviewParts = { prefix: string; fyLabel?: string; padding: number; nextValue: number };

/** The next number as it will print: PREFIX/yy-yy/000001. Null until the parts make a number. */
export function seriesPreview({ prefix, fyLabel, padding, nextValue }: PreviewParts): string | null {
  const p = prefix.trim().toUpperCase();
  const fy = fyShort(fyLabel);
  if (!p || !fy || !Number.isInteger(padding) || padding < 1 || !Number.isInteger(nextValue) || nextValue < 1) return null;
  return `${p}/${fy}/${String(nextValue).padStart(padding, "0")}`;
}

/** Characters in the full number (the year part is always "yy-yy"): what the API limits to `maxLength`. */
export function seriesLength(prefix: string, padding: number): number {
  const digits = Number.isInteger(padding) && padding > 0 ? padding : 0;
  return prefix.trim().length + "/yy-yy/".length + digits;
}

/** "13 of 16 characters". */
export const lengthText = (used: number, max: number = SERIES_MAX_LENGTH): string => `${used} of ${max} characters`;

export const emptyNumberSeriesForm: NumberSeriesForm = { branchId: "", docType: "", fyId: "", prefix: "", padding: 6, nextValue: 1, active: true };

export function seriesToForm(s: NumberSeries): NumberSeriesForm {
  return { branchId: s.branchId ?? "", docType: s.docType ?? "", fyId: s.fyId ?? "", prefix: s.prefix ?? "", padding: s.padding ?? 0, nextValue: s.nextValue ?? 1, active: s.active ?? true };
}

/** The POST body: the start number is the form's next number. */
export function formToNewSeriesRequest(v: { branchId: string; docType: string; fyId: string; prefix: string; padding: number; nextValue: number }): NewNumberSeriesRequest {
  return { branchId: v.branchId, docType: v.docType, fyId: v.fyId, prefix: v.prefix.trim().toUpperCase(), padding: v.padding, startValue: v.nextValue };
}

/** The PUT body (branch, document type and year are fixed after creation). */
export function formToSeriesUpdateRequest(v: { prefix: string; padding: number; nextValue: number; active: boolean }): NumberSeriesUpdateRequest {
  return { prefix: v.prefix.trim().toUpperCase(), padding: v.padding, nextValue: v.nextValue, active: v.active };
}

export const LOCKED_HINT = "Numbers have been issued, so the prefix and digits can't change.";
