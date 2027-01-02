import { newMasterName, type ReferenceField } from "@marunthagam/validation";

export { mrpHint } from "@marunthagam/ui/format";
export { emptyAddForm, formToCreateRequest, idOf, newMaster, newMasterName, REFERENCE_FIELDS, referenceToForm, type ReferenceField, type ReferenceLists } from "@marunthagam/validation";

/** The value the selects use for "nothing chosen" (Radix Select can't hold an empty value). */
export const NOTHING = "NONE";

/** The extra dropdown choices for names that will be added on save (each once). */
export function newMasterOptions(...values: (string | undefined)[]): { value: string; label: string }[] {
  return [...new Set(values)].flatMap((value) => {
    const name = newMasterName(value);
    return value && name ? [{ value, label: `${name} (new)` }] : [];
  });
}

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

/** The Edit medicine fields a picked reference product may fill. */
const EDIT_FILL = ["brand", "genericName", "composition", "manufacturerName", "dosageForm", "packType", "packQuantity", "packLabel", "categoryId", "therapeuticClassId", "packUnitId"] as const;
export type EditFillField = (typeof EDIT_FILL)[number];

/** On an existing medicine a reference product only fills what is still empty; nothing the pharmacy entered is replaced. */
export function blanksFrom(filled: Partial<Record<ReferenceField, string>>, current: Record<EditFillField, string>): Partial<Record<EditFillField, string>> {
  return Object.fromEntries(EDIT_FILL.filter((k) => filled[k] && !current[k].trim()).map((k) => [k, filled[k]]));
}
