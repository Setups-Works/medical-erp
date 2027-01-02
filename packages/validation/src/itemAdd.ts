/**
 * Add medicine (CAT-01 to CAT-04, CAT-14, CAT-25) and barcodes: mirrors ItemCreateRequest / BarcodeRequest in marunthagam-api
 * ItemController (Bean Validation), BarcodeRules (GS1 check digit) and the item / barcode tables (V202612071530,
 * V202612071540). Same messages as the API. Which codes are free, which units convert and which GST applies are the
 * API's answers; lists (departments, categories, units, rates) come from it too.
 */
import { z } from "zod";
import { HSN_PATTERN, ITEM_CODE_PATTERN, PACK_QUANTITY_PATTERN, RX_CHOICES } from "./catalog";

// eslint-disable-next-line no-control-regex
const noControl = /^[^\u0000-\u001f\u007f]*$/;
const text = (max: number) => z.string().trim().max(max, `Use up to ${max} characters.`).regex(noControl, "Remove special characters.");

export const BARCODE_PATTERN = /^[A-Za-z0-9._/-]{3,48}$/;
export const BARCODE_SHAPE_MESSAGE = "Use 3 to 48 letters, digits, . _ / or - only.";
export const BARCODE_CHECK_MESSAGE = "The check digit of this barcode is wrong. Scan it again or check the digits.";
export const BARCODE_REQUIRED_MESSAGE = "Scan or type the barcode.";
export const MONTHS_MESSAGE = "Enter whole months from 1 to 600.";

/** GS1 check digit of a payload: digits weighted 3, 1, 3, 1 … from the right (BarcodeRules.checkDigit). */
export function gs1CheckDigit(payload: string): number {
  let sum = 0;
  for (let i = 0; i < payload.length; i += 1) sum += Number(payload[payload.length - 1 - i]) * (i % 2 === 0 ? 3 : 1);
  return (10 - (sum % 10)) % 10;
}

/** Kinds as the API reads them from the code: digits of length 8 / 12 / 13 / 14 are GS1, 13 starting with 2 is own label. */
export type BarcodeKind = "EAN13" | "EAN8" | "UPCA" | "GTIN14" | "INTERNAL" | "OTHER";

export function barcodeKind(code: string): BarcodeKind {
  if (!/^[0-9]+$/.test(code)) return "OTHER";
  switch (code.length) {
    case 8:
      return "EAN8";
    case 12:
      return "UPCA";
    case 13:
      return code.startsWith("2") ? "INTERNAL" : "EAN13";
    case 14:
      return "GTIN14";
    default:
      return "OTHER";
  }
}

/** The message to show for a barcode, or null when it is acceptable (BarcodeRules.parse). */
export function barcodeProblem(raw: string): string | null {
  const code = raw.trim();
  if (!code) return BARCODE_REQUIRED_MESSAGE;
  if (!BARCODE_PATTERN.test(code)) return BARCODE_SHAPE_MESSAGE;
  if (barcodeKind(code) !== "OTHER" && gs1CheckDigit(code.slice(0, -1)) !== Number(code.slice(-1))) return BARCODE_CHECK_MESSAGE;
  return null;
}

const barcodeCode = z.string().superRefine((v, ctx) => {
  const problem = barcodeProblem(v);
  if (problem) ctx.addIssue({ code: z.ZodIssueCode.custom, message: problem });
});

/** One barcode typed or scanned. */
export const barcodeForm = z.object({ code: barcodeCode });
export type BarcodeForm = z.infer<typeof barcodeForm>;

const months = z
  .string()
  .trim()
  .refine((v) => v === "" || (/^\d{1,3}$/.test(v) && Number(v) >= 1 && Number(v) <= 600), MONTHS_MESSAGE);

export const NO_CHOICE = "";

// Number() only bounds pattern-checked percentages; nothing is calculated with them.
const percent = (max: number, message: string) => z.string().trim().refine((v) => v === "" || (/^\d{1,4}(\.\d{1,2})?$/.test(v) && Number(v) <= max), message);
const above = (a: string, b: string) => a.trim() !== "" && b.trim() !== "" && Number(a) > Number(b);

export const itemAddForm = z
  .object({
    name: z.string().trim().min(1, "Enter the medicine name.").max(200, "Use up to 200 characters.").regex(noControl, "Remove special characters."),
    printName: text(200),
    marketedBy: text(200),
    code: z.string().trim().max(30, "Use up to 30 characters.").regex(ITEM_CODE_PATTERN, "Use letters, digits, / _ or - only."),
    brand: text(120),
    genericName: text(300),
    manufacturerName: text(200),
    department: z.string(),
    nature: z.string(),
    categoryId: z.string(),
    therapeuticClassId: z.string(),
    storageConditionId: z.string(),
    shelfLifeMonths: months,
    warrantyMonths: months,
    barcodeEnabled: z.boolean(),
    batchEnabled: z.boolean(),
    remarks: text(500),
    composition: text(500),
    dosageForm: text(60),
    packType: text(40),
    packQuantity: z
      .string()
      .trim()
      .refine((v) => v === "" || PACK_QUANTITY_PATTERN.test(v), "Enter a number like 10 or 2.5.")
      .refine((v) => v === "" || !PACK_QUANTITY_PATTERN.test(v) || /[1-9]/.test(v), "Pack quantity must be more than zero."),
    packLabel: text(120),
    packUnitId: z.string(),
    looseUnitId: z.string(),
    schedule: z.string(),
    rxRequired: z.enum(RX_CHOICES),
    hsnCode: z
      .string()
      .trim()
      .refine((v) => v === "" || HSN_PATTERN.test(v), "HSN codes have 4, 6 or 8 digits."),
    taxRateId: z.string(),
    taxInclusive: z.boolean(),
    active: z.boolean(),
    barcodes: z.array(z.object({ code: barcodeCode })).max(20, "Add up to 20 barcodes."),
    generateBarcode: z.boolean(),
    purchaseDiscountPct: percent(100, "Enter 0 to 100, with up to 2 decimals."),
    saleDiscountPct: percent(100, "Enter 0 to 100, with up to 2 decimals."),
    maxDiscountPct: percent(100, "Enter 0 to 100, with up to 2 decimals."),
    minMarkupPct: percent(1000, "Enter 0 to 1000, with up to 2 decimals."),
    maxMarkupPct: percent(1000, "Enter 0 to 1000, with up to 2 decimals."),
    commissionPct: percent(100, "Enter 0 to 100, with up to 2 decimals."),
    leadTimeDays: z.string().trim().refine((v) => v === "" || (/^\d{1,3}$/.test(v) && Number(v) <= 365), "Enter a lead time from 0 to 365 days."),
    supplier1: z.string(),
    supplier2: z.string(),
    supplier3: z.string(),
    defaultInWarehouseId: z.string(),
    defaultOutWarehouseId: z.string(),
  })
  .superRefine((v, ctx) => {
    if (v.department === "PHARMA" && !v.batchEnabled) ctx.addIssue({ code: z.ZodIssueCode.custom, path: ["batchEnabled"], message: "Pharma medicines are always tracked by batch." });
    if (v.looseUnitId && !v.packUnitId) ctx.addIssue({ code: z.ZodIssueCode.custom, path: ["packUnitId"], message: "Choose the pack unit before the loose unit." });
    if (v.looseUnitId && v.looseUnitId === v.packUnitId) ctx.addIssue({ code: z.ZodIssueCode.custom, path: ["looseUnitId"], message: "The loose unit must be different from the pack unit." });
    if (above(v.saleDiscountPct, v.maxDiscountPct)) ctx.addIssue({ code: z.ZodIssueCode.custom, path: ["saleDiscountPct"], message: "The usual sale discount can't be above the maximum discount." });
    if (above(v.minMarkupPct, v.maxMarkupPct)) ctx.addIssue({ code: z.ZodIssueCode.custom, path: ["minMarkupPct"], message: "The minimum mark-up can't be above the maximum." });
    const chosen = new Set<string>();
    (["supplier1", "supplier2", "supplier3"] as const).forEach((k) => {
      if (v[k] && chosen.has(v[k])) ctx.addIssue({ code: z.ZodIssueCode.custom, path: [k], message: "Choose a different supplier." });
      if (v[k]) chosen.add(v[k]);
    });
    const seen = new Set<string>();
    v.barcodes.forEach((b, i) => {
      const key = b.code.trim().toLowerCase();
      if (key && seen.has(key)) ctx.addIssue({ code: z.ZodIssueCode.custom, path: ["barcodes", i, "code"], message: `The barcode ${b.code.trim()} is listed twice.` });
      seen.add(key);
    });
  });
export type ItemAddForm = z.infer<typeof itemAddForm>;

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

const blank = (s: string) => (s.trim() === "" ? undefined : s.trim());
/** What a dropdown sends as an id: nothing when it holds a new name. */
export const idOf = (s: string) => (newMasterName(s) === undefined ? blank(s) : undefined);

/** The request the API takes: blank = not set, Rx UNSET = unknown, ids only when chosen. */
export function formToCreateRequest(v: ItemAddForm) {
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
function defaultsOf(v: ItemAddForm) {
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
