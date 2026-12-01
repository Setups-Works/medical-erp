import type { ItemDetail, ItemUpdateRequest } from "@meno/api-client";
import type { Tint } from "@meno/ui";
import type { ItemForm } from "@meno/validation";

/** The value the filter selects use for "no filter" (Radix Select can't hold an empty value). */
export const ANY = "ANY";

/** The API's code for "schedule not set yet" in the schedule filter (ItemController). */
export const NO_SCHEDULE = "NONE";

/** Search starts at 2 letters, like the API (CATALOG_SEARCH_TOO_SHORT). */
export const MIN_SEARCH = 2;

/** What to send as `q`: trimmed, single spaces, nothing until it is long enough. */
export function searchTerm(raw: string): string | undefined {
  const t = raw.trim().replace(/\s+/g, " ");
  return t.length >= MIN_SEARCH ? t : undefined;
}

/** "Strip of 15" from pack type + quantity; the DrugDB packaging label when that is all there is. */
export function packText(item: { packType?: string; packQuantity?: string; packLabel?: string }): string {
  if (item.packType && item.packQuantity) return `${item.packType} of ${item.packQuantity}`;
  if (item.packType) return item.packType;
  return item.packLabel ?? "";
}

/**
 * Schedule in words with a tint. Not set yet is shown on purpose: a pharmacist must confirm it before the
 * medicine is sold (catalog rule 2). Never colour alone (DESIGN_LANGUAGE §4).
 */
export function scheduleBadge(item: { schedule?: string; scheduleLabel?: string }): { label: string; tint: Tint } {
  if (!item.schedule) return { label: "Schedule not set", tint: "amber" };
  return { label: item.scheduleLabel ?? item.schedule, tint: item.schedule === "OTC" ? "slate" : "violet" };
}

/** "Showing 51–100 of 312" for the page envelope. */
export function rangeLabel(page: number, size: number, total: number): string {
  if (total === 0) return "No medicines";
  const first = page * size + 1;
  const last = Math.min(total, (page + 1) * size);
  return `Showing ${first}–${last} of ${total}`;
}

/** The edit form's starting values from the API (null / missing = empty; Rx not confirmed = "UNSET"). */
export function itemToForm(item: ItemDetail): ItemForm {
  return {
    name: item.name ?? "",
    printName: item.printName ?? "",
    code: item.code ?? "",
    brand: item.brand ?? "",
    genericName: item.genericName ?? "",
    manufacturerName: item.manufacturerName ?? "",
    composition: item.composition ?? "",
    dosageForm: item.dosageForm ?? "",
    packType: item.packType ?? "",
    packQuantity: item.packQuantity ?? "",
    packLabel: item.packLabel ?? "",
    schedule: item.schedule ?? "",
    rxRequired: item.rxRequired == null ? "UNSET" : item.rxRequired ? "YES" : "NO",
    hsnCode: item.hsnCode ?? "",
    active: item.active ?? true,
  };
}

/** The PUT body: every value (PUT replaces them all), blank text as null so the API clears it. */
export function formToItemRequest(v: ItemForm): ItemUpdateRequest {
  const t = (s: string) => (s.trim() === "" ? undefined : s.trim());
  return {
    name: v.name.trim(),
    printName: t(v.printName),
    code: t(v.code),
    brand: t(v.brand),
    genericName: t(v.genericName),
    manufacturerName: t(v.manufacturerName),
    composition: t(v.composition),
    dosageForm: t(v.dosageForm),
    packType: t(v.packType),
    packQuantity: t(v.packQuantity),
    packLabel: t(v.packLabel),
    schedule: t(v.schedule),
    rxRequired: v.rxRequired === "UNSET" ? undefined : v.rxRequired === "YES",
    hsnCode: t(v.hsnCode),
    active: v.active,
  };
}

/** Where to edit a medicine. A static export can't pre-render ids, so the id is a query parameter (ADR-0003). */
export const editItemHref = (id: string) => `/masters/items/edit/?id=${encodeURIComponent(id)}`;

/** Where to open a medicine's details (same static-export reason as {@link editItemHref}). */
export const itemHref = (id: string) => `/masters/items/detail/?id=${encodeURIComponent(id)}`;

/** The audit entry's value names (ItemEditService) in words. */
const FIELD_LABELS: Record<string, string> = {
  code: "Code",
  name: "Medicine name",
  printName: "Print name",
  brand: "Brand",
  genericName: "Generic name",
  composition: "Composition",
  manufacturer: "Manufacturer",
  dosageForm: "Dosage form",
  packType: "Pack type",
  packQuantity: "Units in a pack",
  packLabel: "Pack label",
  schedule: "Schedule",
  rxRequired: "Prescription required",
  hsnCode: "HSN code",
  active: "Status",
};

function valueText(key: string, v: unknown): string {
  if (v === null || v === undefined || v === "") return "empty";
  if (key === "active") return v === true ? "Active" : "Inactive";
  if (key === "rxRequired") return v === true ? "Yes" : "No";
  return String(v);
}

/** One line per changed value: "Schedule: empty → H". Only the changed values are in the entry (the API keeps just those). */
export function changeLines(before: Record<string, unknown> | undefined, after: Record<string, unknown> | undefined): { field: string; from: string; to: string }[] {
  const keys = Object.keys(after ?? before ?? {});
  return keys.map((k) => ({ field: FIELD_LABELS[k] ?? k, from: valueText(k, before?.[k]), to: valueText(k, after?.[k]) }));
}
