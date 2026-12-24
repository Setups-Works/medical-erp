import type { ItemCreateRequest } from "@marunthagam/api-client";
import { formatMoney } from "@marunthagam/ui";
import type { ItemAddForm } from "@marunthagam/validation";

/** The value the selects use for "nothing chosen" (Radix Select can't hold an empty value). */
export const NOTHING = "NONE";

/** Add medicine starts empty; the nature is "Finished goods" until chosen, flags are on. */
export const emptyAddForm: ItemAddForm = {
  name: "", printName: "", marketedBy: "", code: "", brand: "", genericName: "", manufacturerName: "", department: "", nature: "GOODS",
  categoryId: "", therapeuticClassId: "", storageConditionId: "", shelfLifeMonths: "", warrantyMonths: "",
  barcodeEnabled: true, batchEnabled: true, remarks: "", composition: "", dosageForm: "", packType: "", packQuantity: "",
  packLabel: "", packUnitId: "", looseUnitId: "", schedule: "", rxRequired: "UNSET", hsnCode: "", taxRateId: "",
  taxInclusive: false, active: true, barcodes: [], generateBarcode: false,
  purchaseDiscountPct: "", saleDiscountPct: "", maxDiscountPct: "", minMarkupPct: "", maxMarkupPct: "", commissionPct: "",
  leadTimeDays: "", supplier1: "", supplier2: "", supplier3: "", defaultInWarehouseId: "", defaultOutWarehouseId: "",
};

/**
 * A category, class or unit that isn't in the masters yet: the dropdown holds "NEW:<name>" instead of an id, and the API
 * adds it with the medicine.
 */
const NEW_PREFIX = "NEW:";
export const newMaster = (name: string) => `${NEW_PREFIX}${name}`;
/** The name inside a "NEW:<name>" value, or undefined for an id or nothing. */
export const newMasterName = (value: string | undefined) => (value?.startsWith(NEW_PREFIX) ? value.slice(NEW_PREFIX.length) : undefined);

/** The extra dropdown choices for names that will be added on save (each once). */
export function newMasterOptions(...values: (string | undefined)[]): { value: string; label: string }[] {
  return [...new Set(values)].flatMap((value) => {
    const name = newMasterName(value);
    return value && name ? [{ value, label: `${name} (new)` }] : [];
  });
}

const blank = (s: string) => (s.trim() === "" ? undefined : s.trim());

type Choice = { value: string; label: string };
/** The last choice of a dropdown that can create its own entries without leaving the page. */
export const ADD_NEW = "__ADD_NEW__";
export const withNew = (list: Choice[], noun: string): Choice[] => [...list, { value: ADD_NEW, label: `+ Add new ${noun}…` }];
export const choose = (list: Choice[], none: string): Choice[] => [{ value: NOTHING, label: none }, ...list];

/** Categories or classes as dropdown choices: each top group, then its sub-groups as "Top › Sub". */
export function groupChoices(rows: readonly { id?: string; name?: string; parentId?: string }[] = []): Choice[] {
  return rows.filter((r) => !r.parentId).flatMap((t) => [{ value: t.id ?? "", label: t.name ?? "" }, ...rows.filter((r) => r.parentId === t.id).map((c) => ({ value: c.id ?? "", label: `${t.name} › ${c.name}` }))]);
}
export const unitChoices = (units: readonly { id?: string; code?: string; name?: string }[] = []): Choice[] => units.map((u) => ({ value: u.id ?? "", label: `${u.name} (${u.code})` }));

/** What a dropdown sends as an id: nothing when it holds a new name. */
export const idOf = (s: string) => (newMasterName(s) === undefined ? blank(s) : undefined);

/** The request the API takes: blank = not set, Rx UNSET = unknown, ids only when chosen. */
export function formToCreateRequest(v: ItemAddForm): ItemCreateRequest {
  return {
    name: v.name.trim(),
    code: blank(v.code),
    printName: blank(v.printName),
    marketedBy: blank(v.marketedBy),
    brand: blank(v.brand),
    genericName: blank(v.genericName),
    composition: blank(v.composition),
    manufacturerName: blank(v.manufacturerName),
    dosageForm: blank(v.dosageForm),
    packType: blank(v.packType),
    packQuantity: blank(v.packQuantity),
    packLabel: blank(v.packLabel),
    schedule: blank(v.schedule),
    rxRequired: v.rxRequired === "UNSET" ? undefined : v.rxRequired === "YES",
    hsnCode: blank(v.hsnCode),
    active: v.active,
    department: blank(v.department),
    nature: blank(v.nature),
    categoryId: idOf(v.categoryId),
    categoryName: newMasterName(v.categoryId),
    therapeuticClassId: idOf(v.therapeuticClassId),
    therapeuticClassName: newMasterName(v.therapeuticClassId),
    storageConditionId: blank(v.storageConditionId),
    packUnitId: idOf(v.packUnitId),
    packUnitName: newMasterName(v.packUnitId),
    looseUnitId: blank(v.looseUnitId),
    taxRateId: blank(v.taxRateId),
    taxInclusive: v.taxInclusive,
    shelfLifeMonths: blank(v.shelfLifeMonths) ? Number(v.shelfLifeMonths) : undefined,
    warrantyMonths: blank(v.warrantyMonths) ? Number(v.warrantyMonths) : undefined,
    barcodeEnabled: v.barcodeEnabled,
    batchEnabled: v.batchEnabled,
    remarks: blank(v.remarks),
    barcodes: v.barcodes.map((b) => b.code.trim()).filter(Boolean),
    generateBarcode: v.generateBarcode,
    defaults: defaultsOf(v),
  };
}

/** The price and stock defaults, or undefined when none were entered. Suppliers keep their order. */
function defaultsOf(v: ItemAddForm): ItemCreateRequest["defaults"] {
  const suppliers = [v.supplier1, v.supplier2, v.supplier3].filter(Boolean);
  const defaults = {
    purchaseDiscountPct: blank(v.purchaseDiscountPct),
    saleDiscountPct: blank(v.saleDiscountPct),
    maxDiscountPct: blank(v.maxDiscountPct),
    minMarkupPct: blank(v.minMarkupPct),
    maxMarkupPct: blank(v.maxMarkupPct),
    commissionPct: blank(v.commissionPct),
    leadTimeDays: blank(v.leadTimeDays) ? Number(v.leadTimeDays) : undefined,
    preferredSupplierIds: suppliers.length ? suppliers : undefined,
    defaultInWarehouseId: blank(v.defaultInWarehouseId),
    defaultOutWarehouseId: blank(v.defaultOutWarehouseId),
  };
  return Object.values(defaults).some((x) => x !== undefined) ? defaults : undefined;
}

/** Which tab holds a field, so a failed save can open the tab with the first error. */
export const FIELD_TABS: Record<string, "details" | "pharmacy" | "tax" | "stock"> = {
  name: "details", printName: "details", marketedBy: "details", code: "details", brand: "details", genericName: "details", manufacturerName: "details",
  department: "details", nature: "details", categoryId: "details", therapeuticClassId: "details", remarks: "details", active: "details",
  composition: "pharmacy", dosageForm: "pharmacy", packType: "pharmacy", packQuantity: "pharmacy", packLabel: "pharmacy", schedule: "pharmacy",
  rxRequired: "pharmacy", storageConditionId: "pharmacy", shelfLifeMonths: "pharmacy", warrantyMonths: "pharmacy",
  hsnCode: "tax", taxRateId: "tax", taxInclusive: "tax",
  purchaseDiscountPct: "tax", saleDiscountPct: "tax", maxDiscountPct: "tax", minMarkupPct: "tax", maxMarkupPct: "tax", commissionPct: "tax",
  leadTimeDays: "stock", supplier1: "stock", supplier2: "stock", supplier3: "stock", defaultInWarehouseId: "stock", defaultOutWarehouseId: "stock",
  packUnitId: "stock", looseUnitId: "stock", barcodeEnabled: "stock", batchEnabled: "stock", barcodes: "stock", generateBarcode: "stock",
};

export type AddTab = "details" | "pharmacy" | "tax" | "stock";

/** The tab of the first field with an error (fields are listed in tab order), or null. */
export function firstErrorTab(fields: string[]): AddTab | null {
  const order: AddTab[] = ["details", "pharmacy", "tax", "stock"];
  const tabs = fields.map((f) => FIELD_TABS[f.split(".")[0] ?? ""]).filter((t): t is AddTab => Boolean(t));
  return order.find((t) => tabs.includes(t)) ?? null;
}

/** "EAN-13" style label per kind, for screens that only have the code. */
export const BARCODE_KIND_LABELS: Record<string, string> = { EAN13: "EAN-13", EAN8: "EAN-8", UPCA: "UPC-A", GTIN14: "GTIN-14", INTERNAL: "Own label", OTHER: "Other" };

/** "12.00% + 1.00% cess" or "Not set yet". */
export function gstText(gst: { source?: string; rate?: string; cess?: string } | undefined): string {
  if (!gst || gst.source === "NONE" || !gst.rate) return "Not set yet";
  const cess = gst.cess && Number(gst.cess) > 0 ? ` + ${gst.cess}% cess` : "";
  return `${gst.rate}%${cess}`;
}

/** Where the GST came from, in words. */
export function gstSourceText(source: string | undefined): string {
  if (source === "HSN") return "From the HSN code";
  if (source === "ITEM") return "This medicine's own rate";
  return "Add the HSN code, or choose a rate for a non-pharma item";
}

/** The form fields a reference product can fill (barcode, HSN, GST, schedule and Rx are never filled: the pharmacist decides). */
export const REFERENCE_FIELDS = ["name", "printName", "brand", "genericName", "composition", "manufacturerName", "dosageForm", "packType", "packQuantity", "packLabel", "packUnitId", "categoryId", "therapeuticClassId", "remarks"] as const;
export type ReferenceField = (typeof REFERENCE_FIELDS)[number];

/** The master lists a reference value is matched against by name; a value without a match is added when the medicine is saved. */
export type ReferenceLists = { categories?: readonly { id?: string; name?: string }[]; therapeuticClasses?: readonly { id?: string; name?: string }[]; units?: readonly { id?: string; code?: string; name?: string }[] };

/** "15.0000" → "15" (the form shows a pack size the way a person writes it). */
function plainNumber(v: number | string | undefined): string {
  if (v === undefined || v === "") return "";
  const n = Number(v);
  return Number.isFinite(n) && n > 0 ? String(n) : "";
}

const same = (a?: string, b?: string) => Boolean(a && b && a.trim().toLowerCase() === b.trim().toLowerCase());

/** Longest category / class name the masters hold; a longer one is left for the user to shorten. */
const GROUP_NAME_MAX = 100;

/** The id of the group with this name, or the name marked as new. */
function groupValue(name: string | undefined, list: ReferenceLists["categories"]): string | undefined {
  const n = name?.trim().replace(/\s+/g, " ");
  if (!n || n.length > GROUP_NAME_MAX) return undefined;
  return list?.find((c) => same(c.name, n))?.id ?? newMaster(n);
}

/** The id of the unit with this name or code, or the name marked as new (it needs a letter or digit to get a code). */
function unitValue(packType: string | undefined, list: ReferenceLists["units"]): string | undefined {
  const n = packType?.trim().replace(/\s+/g, " ");
  if (!n || !/[a-z0-9]/i.test(n)) return undefined;
  return (list?.find((u) => same(u.name, n)) ?? list?.find((u) => same(u.code, n)))?.id ?? newMaster(n);
}

/** "Dolo 650 Tablet" → "Dolo 650": the brand is the name without its trailing dosage form. */
function brandOf(name?: string, dosageForm?: string): string | undefined {
  const n = name?.trim();
  const f = dosageForm?.trim();
  if (!n) return undefined;
  if (f && n.toLowerCase().endsWith(` ${f.toLowerCase()}`)) return n.slice(0, n.length - f.length).trim() || undefined;
  return n;
}

/** "Caffeine (50mg) + Paracetamol (650mg)" → "Caffeine + Paracetamol": the salts without their strengths. */
function genericOf(composition?: string): string | undefined {
  const g = composition?.replace(/\s*\([^)]*\)/g, "").replace(/\s+/g, " ").trim();
  return g || undefined;
}

/**
 * What a picked reference product puts in the form, field by field. Empty values are left out so a field the provider
 * doesn't know keeps what the user already typed. The MRP is a hint on screen only, never a form value. The reference
 * has one grouping, the therapeutic class, so it fills the category too; the user can change either.
 */
export function referenceToForm(
  p: { name?: string; composition?: string; manufacturer?: string; dosageForm?: string; packType?: string; packQuantity?: number | string; packaging?: string; primaryUse?: string[]; therapeuticClass?: string },
  lists: ReferenceLists = {},
): Partial<Record<ReferenceField, string>> {
  const out: Partial<Record<ReferenceField, string>> = {
    name: p.name?.trim(),
    printName: p.name?.trim(),
    brand: brandOf(p.name, p.dosageForm),
    genericName: genericOf(p.composition),
    composition: p.composition?.trim(),
    manufacturerName: p.manufacturer?.trim(),
    dosageForm: p.dosageForm?.trim(),
    packType: p.packType?.trim(),
    packQuantity: plainNumber(p.packQuantity),
    packLabel: p.packaging?.trim(),
    packUnitId: unitValue(p.packType, lists.units),
    categoryId: groupValue(p.therapeuticClass, lists.categories),
    therapeuticClassId: groupValue(p.therapeuticClass, lists.therapeuticClasses),
    remarks: p.primaryUse && p.primaryUse.length > 0 ? `Used for: ${p.primaryUse.join(", ")}` : undefined,
  };
  for (const k of REFERENCE_FIELDS) if (!out[k]) delete out[k];
  return out;
}

/** The Edit medicine fields a picked reference product may fill. */
const EDIT_FILL = ["brand", "genericName", "composition", "manufacturerName", "dosageForm", "packType", "packQuantity", "packLabel", "categoryId", "therapeuticClassId", "packUnitId"] as const;
export type EditFillField = (typeof EDIT_FILL)[number];

/** On an existing medicine a reference product only fills what is still empty; nothing the pharmacy entered is replaced. */
export function blanksFrom(filled: Partial<Record<ReferenceField, string>>, current: Record<EditFillField, string>): Partial<Record<EditFillField, string>> {
  return Object.fromEntries(EDIT_FILL.filter((k) => filled[k] && !current[k].trim()).map((k) => [k, filled[k]]));
}

/** "₹32.28" hint for the reference's MRP (display only; the real MRP is entered per batch at purchase). */
export function mrpHint(mrp: number | string | undefined): string | null {
  if (mrp === undefined || mrp === "") return null;
  const text = String(mrp);
  return Number(text) > 0 ? formatMoney(text) : null;
}
