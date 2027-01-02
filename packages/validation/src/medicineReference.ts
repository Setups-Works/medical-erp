/**
 * The Indian medicine reference (CAT-24) in Add medicine, on the web and the phone: how much must be typed before it is searched, and
 * what a picked product puts in the form. marunthagam-api is the only caller of the provider.
 */
import { newMaster } from "./itemAdd";

/** The API needs at least this many characters. */
export const REFERENCE_MIN = 2;
/** The search waits for this pause in the typing. */
export const REFERENCE_PAUSE_MS = 200;
/** The text as it is searched: no spaces around it, single ones inside. */
export const referenceQuery = (typed: string) => typed.trim().replace(/\s+/g, " ");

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
