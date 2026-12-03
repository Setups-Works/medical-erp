import type { DrugSchedule, ScheduleRuleRequest, Brand, BrandUpdateRequest, Manufacturer, ManufacturerRequest, Unit, NewUnitRequest, UnitUpdateRequest, Category, NewBrandRequest, NewCompositionRequest, ItemDetail, ItemUpdateRequest, StorageCondition, StorageConditionRequest } from "@meno/api-client";
import type { Tint } from "@meno/ui";
import type { UnitForm, ScheduleRuleForm, ManufacturerForm, BrandForm, CompositionForm, CompositionLineForm, ItemForm, StorageConditionForm } from "@meno/validation";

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

// ---------------------------------------------------------------- categories and storage (CAT-06)

export const KIND_CATEGORY = "CATEGORY";
export const KIND_THERAPEUTIC_CLASS = "THERAPEUTIC_CLASS";

/** The Active / Inactive / All switch every master list shares. */
export type StatusFilter = "ACTIVE" | "INACTIVE" | "ALL";
export const STATUS_OPTIONS = [
  { value: "ACTIVE", label: "Active" },
  { value: "INACTIVE", label: "Inactive" },
  { value: "ALL", label: "All" },
] as const;
/** The `active` query value for a status: undefined means both. */
export const statusToActive = (s: StatusFilter): boolean | undefined => (s === "ALL" ? undefined : s === "ACTIVE");
export const statusMatches = (s: StatusFilter, active?: boolean): boolean => s === "ALL" || (s === "ACTIVE" ? !!active : !active);

export type GroupNode = { group: Category; children: Category[] };

/**
 * The flat list (the API sends each top-level group followed by its sub-groups) as a tree for one kind. Inactive
 * groups are left out unless asked for; a sub-group is never shown without its parent.
 */
export function groupTree(rows: Category[], kind: string, status: StatusFilter): GroupNode[] {
  const ofKind = rows.filter((r) => r.kind === kind);
  const match = (r: { active?: boolean }) => statusMatches(status, r.active);
  return ofKind
    .filter((r) => !r.parentId)
    .map((group) => ({ group, children: ofKind.filter((r) => r.parentId === group.id && match(r)) }))
    // Under "Inactive" an active parent still shows when one of its sub-groups is inactive, so the sub-group has its parent.
    .filter(({ group, children }) => match(group) || children.length > 0);
}

/** "2–8 °C", "up to 25 °C", "from 2 °C", or "" when no range is set. */
export function temperatureText(min?: number, max?: number): string {
  if (min != null && max != null) return `${min}–${max} °C`;
  if (max != null) return `up to ${max} °C`;
  if (min != null) return `from ${min} °C`;
  return "";
}

export const emptyStorageForm: StorageConditionForm = { name: "", minTempC: "", maxTempC: "", coldChain: false, active: true };

export function storageToForm(c: StorageCondition): StorageConditionForm {
  return { name: c.name ?? "", minTempC: c.minTempC == null ? "" : String(c.minTempC), maxTempC: c.maxTempC == null ? "" : String(c.maxTempC), coldChain: c.coldChain ?? false, active: c.active ?? true };
}

/** The body for create and PUT: blank temperatures are left out (the API stores "no limit"). */
export function formToStorageRequest(v: StorageConditionForm): StorageConditionRequest {
  return {
    name: v.name.trim(),
    minTempC: v.minTempC.trim() === "" ? undefined : Number(v.minTempC),
    maxTempC: v.maxTempC.trim() === "" ? undefined : Number(v.maxTempC),
    coldChain: v.coldChain,
    active: v.active,
  };
}

// ---------------------------------------------------------------- salts and compositions (CAT-15)

export const emptyLine: CompositionLineForm = { saltId: "", saltName: "", strength: "", unit: "" };
export const emptyCompositionForm: CompositionForm = { lines: [{ ...emptyLine }] };

/** The POST body: strengths as numbers, units as the API's codes. */
export function formToCompositionRequest(v: CompositionForm): NewCompositionRequest {
  return { lines: v.lines.map((l) => ({ saltId: l.saltId, strength: Number(l.strength), unit: l.unit })) };
}

// ---------------------------------------------------------------- brands (CAT-16)

/** The value the company selects use for "none" (Radix Select can't hold an empty value). */
export const NO_COMPANY = "NONE";

export const emptyBrandForm: BrandForm = { name: "", manufacturerId: "", marketerId: "", active: true };

export function brandToForm(b: Brand): BrandForm {
  return { name: b.name ?? "", manufacturerId: b.manufacturerId ?? "", marketerId: b.marketerId ?? "", active: b.active ?? true };
}

/** The create body: companies left out when none is chosen. */
export function formToNewBrand(v: BrandForm): NewBrandRequest {
  return { name: v.name.trim(), manufacturerId: v.manufacturerId || undefined, marketerId: v.marketerId || undefined };
}

/** The PUT body: every value (PUT replaces them all); no company clears it. */
export function formToBrandUpdate(v: BrandForm): BrandUpdateRequest {
  return { name: v.name.trim(), manufacturerId: v.manufacturerId || undefined, marketerId: v.marketerId || undefined, active: v.active };
}

/** "Made by Alpha · Sold by Beta", one side alone, "Made and sold by Alpha" for the same company, or "" for none. */
export function brandCompanies(b: { manufacturerName?: string; marketerName?: string }): string {
  const { manufacturerName: made, marketerName: sold } = b;
  if (made && sold && made === sold) return `Made and sold by ${made}`;
  return [made && `Made by ${made}`, sold && `Sold by ${sold}`].filter(Boolean).join(" · ");
}

// ---------------------------------------------------------------- manufacturers and marketers (CAT-16)

export const emptyManufacturerForm: ManufacturerForm = { name: "", manufacturer: true, marketer: false, gstin: "", contactPerson: "", phone: "", email: "", address: "", active: true };

export function manufacturerToForm(m: Manufacturer): ManufacturerForm {
  return { name: m.name ?? "", manufacturer: m.manufacturer ?? true, marketer: m.marketer ?? false, gstin: m.gstin ?? "", contactPerson: m.contactPerson ?? "", phone: m.phone ?? "", email: m.email ?? "", address: m.address ?? "", active: m.active ?? true };
}

/** The body for create and PUT (PUT replaces every value): blank text is left out, so the API clears it. */
export function formToManufacturerRequest(v: { name: string; manufacturer: boolean; marketer: boolean; gstin: string; contactPerson: string; phone: string; email: string; address: string; active: boolean }): ManufacturerRequest {
  const t = (s: string) => (s.trim() === "" ? undefined : s.trim());
  return { name: v.name.trim(), manufacturer: v.manufacturer, marketer: v.marketer, gstin: t(v.gstin), contactPerson: t(v.contactPerson), phone: t(v.phone), email: t(v.email), address: t(v.address), active: v.active };
}

/** "Manufacturer", "Marketer" or "Manufacturer and marketer". */
export function companyRoleText(m: { manufacturer?: boolean; marketer?: boolean }): string {
  if (m.manufacturer && m.marketer) return "Manufacturer and marketer";
  return m.marketer ? "Marketer" : "Manufacturer";
}

/** "3 brands · 12 medicines", with singular forms; "No brands or medicines yet" when it has none. */
export function companyUsageText(m: { brandCount?: number; itemCount?: number }): string {
  const brands = m.brandCount ?? 0;
  const items = m.itemCount ?? 0;
  if (brands === 0 && items === 0) return "No brands or medicines yet";
  return [`${brands} ${brands === 1 ? "brand" : "brands"}`, `${items} ${items === 1 ? "medicine" : "medicines"}`].join(" · ");
}

// ---------------------------------------------------------------- drug classification (CAT-03)

const triToForm = (v?: boolean): "UNSET" | "YES" | "NO" => (v == null ? "UNSET" : v ? "YES" : "NO");
const triFromForm = (v: "UNSET" | "YES" | "NO"): boolean | undefined => (v === "UNSET" ? undefined : v === "YES");

export function scheduleToForm(s: DrugSchedule): ScheduleRuleForm {
  return { rxRequired: triToForm(s.rxRequired), registerRequired: triToForm(s.registerRequired), retentionYears: s.retentionYears == null ? "" : String(s.retentionYears), source: s.source ?? "" };
}

/** The PUT body: every value; "not confirmed yet" and blank text are left out so the API clears them. */
export function formToScheduleRequest(v: ScheduleRuleForm): ScheduleRuleRequest {
  return { rxRequired: triFromForm(v.rxRequired), registerRequired: triFromForm(v.registerRequired), retentionYears: v.retentionYears.trim() === "" ? undefined : Number(v.retentionYears), source: v.source.trim() === "" ? undefined : v.source.trim() };
}

/** What has been recorded, in words; "Not confirmed yet" when nothing has. */
export function scheduleRuleText(s: { rxRequired?: boolean; registerRequired?: boolean; retentionYears?: number }): string {
  const parts = [
    s.rxRequired != null && `Prescription ${s.rxRequired ? "required" : "not required"}`,
    s.registerRequired != null && `Register ${s.registerRequired ? "required" : "not required"}`,
    s.retentionYears != null && `Keep records ${s.retentionYears} ${s.retentionYears === 1 ? "year" : "years"}`,
  ].filter(Boolean);
  return parts.length ? parts.join(" · ") : "Not confirmed yet";
}

// ---------------------------------------------------------------- units (CAT-17)

export const emptyUnitForm: UnitForm = { code: "", name: "", allowsDecimal: false, active: true };

export function unitToForm(u: Unit): UnitForm {
  return { code: u.code ?? "", name: u.name ?? "", allowsDecimal: u.allowsDecimal ?? false, active: u.active ?? true };
}

/** The body to create a unit: new units are always active, so the API takes no `active`. */
export function formToNewUnitRequest(v: { code: string; name: string; allowsDecimal: boolean }): NewUnitRequest {
  return { code: v.code.trim().toUpperCase(), name: v.name.trim(), allowsDecimal: v.allowsDecimal };
}

/** The body for PUT (replaces every value). */
export function formToUnitUpdateRequest(v: { code: string; name: string; allowsDecimal: boolean; active: boolean }): UnitUpdateRequest {
  return { ...formToNewUnitRequest(v), active: v.active };
}

/** The badge text for how quantities in this unit are counted. */
export function unitDecimalText(u: { allowsDecimal?: boolean }): string {
  return u.allowsDecimal ? "Allows decimals" : "Whole numbers only";
}
