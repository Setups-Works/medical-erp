/**
 * Goods received note (PUR-03): mirrors GoodsReceiptRules / GoodsReceiptService in marunthagam-api and the goods_receipt
 * constraints (V202612031800). A GRN is a record only: it takes no stock. Quantities and the printed MRP stay strings
 * (AGENTS.md rule 5); the comparisons below are done on whole thousandths (BigInt), never on JS numbers. The limits
 * (lines, notes, batch, challan) come from `GET /goods-receipts/options`; the fallbacks are used until it has answered.
 */
import { z } from "zod";

/** Quantity: 0 or more, below 100000, up to 3 decimals. Same pattern and message as GoodsReceiptRules. */
export const GRN_QTY_PATTERN = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,3})?$/;
export const GRN_QTY_MESSAGE = "Enter a quantity of 0 or more and below 100000, with up to 3 decimals.";
/** Printed MRP: above 0, below 1000000, up to 4 decimals. */
export const GRN_MRP_PATTERN = /^(0|[1-9][0-9]{0,5})(\.[0-9]{1,4})?$/;
export const GRN_MRP_MESSAGE = "Enter an MRP above 0 and below 1000000, with up to 4 decimals.";
export const GRN_DEFAULT_MAX_LINES = 200;
export const GRN_DEFAULT_NOTES_MAX = 500;
export const GRN_DEFAULT_LINE_NOTES_MAX = 200;
export const GRN_DEFAULT_CHALLAN_NO_MAX = 40;
export const GRN_DEFAULT_BATCH_NO_MAX = 30;
export const GRN_DEFAULT_REASON_MAX = 200;

export type GoodsReceiptLimits = {
  maxLines?: number;
  notesMaxLength?: number;
  lineNotesMaxLength?: number;
  challanNoMaxLength?: number;
  batchNoMaxLength?: number;
  /** yyyy-MM-dd; the challan and manufacturing dates may not be after it. Defaults to the browser's today. */
  today?: string;
  /** The person works at more than one branch, so the note must say which. */
  branchRequired?: boolean;
};

const localToday = () => {
  const n = new Date();
  return `${n.getFullYear()}-${String(n.getMonth() + 1).padStart(2, "0")}-${String(n.getDate()).padStart(2, "0")}`;
};

/** A quantity text as whole thousandths; empty or not a quantity yet counts as 0 (the pattern check reports it). */
export function milli(v: string | undefined): bigint {
  const t = (v ?? "").trim();
  if (!GRN_QTY_PATTERN.test(t)) return 0n;
  const [whole = "0", frac = ""] = t.split(".");
  return BigInt(whole) * 1000n + BigInt(frac.padEnd(3, "0"));
}

/** A quantity box may stay empty (it means 0); when filled it follows the quantity pattern. */
const qty = z
  .string()
  .trim()
  .refine((v) => v === "" || GRN_QTY_PATTERN.test(v), GRN_QTY_MESSAGE);

/** Builds the goods received note form schema with the API's own limits (options). */
export function goodsReceiptFormFor(limits: GoodsReceiptLimits = {}) {
  const maxLines = limits.maxLines ?? GRN_DEFAULT_MAX_LINES;
  const notesMax = limits.notesMaxLength ?? GRN_DEFAULT_NOTES_MAX;
  const lineNotesMax = limits.lineNotesMaxLength ?? GRN_DEFAULT_LINE_NOTES_MAX;
  const challanMax = limits.challanNoMaxLength ?? GRN_DEFAULT_CHALLAN_NO_MAX;
  const batchMax = limits.batchNoMaxLength ?? GRN_DEFAULT_BATCH_NO_MAX;
  const line = z.object({
    itemId: z.string().min(1, "Choose the medicine."),
    itemName: z.string(),
    batchNo: z
      .string()
      .trim()
      .min(1, `Enter the batch number, up to ${batchMax} characters.`)
      .max(batchMax, `Enter the batch number, up to ${batchMax} characters.`),
    mfgDate: z.string(),
    expiryDate: z.string().min(1, "Enter the expiry date."),
    mrp: z
      .string()
      .trim()
      .refine((v) => GRN_MRP_PATTERN.test(v) && /[1-9]/.test(v), GRN_MRP_MESSAGE),
    receivedQty: qty,
    freeQty: qty,
    shortQty: qty,
    excessQty: qty,
    damagedQty: qty,
    notes: z.string().max(lineNotesMax, `Notes can be up to ${lineNotesMax} characters.`),
  });
  return z
    .object({
      supplierId: z.string().min(1, "Choose a supplier."),
      branchId: z.string(),
      challanNo: z.string().trim().max(challanMax, `The challan / bill number can be up to ${challanMax} characters.`),
      challanDate: z.string(),
      notes: z.string().max(notesMax, `Notes can be up to ${notesMax} characters.`),
      lines: z
        .array(line)
        .min(1, "Add at least one medicine to the goods received note.")
        .max(maxLines, `A goods received note can have at most ${maxLines} lines. Split it into two notes.`),
    })
    .superRefine((v, ctx) => {
      const today = limits.today ?? localToday();
      if (limits.branchRequired && !v.branchId) ctx.addIssue({ code: "custom", path: ["branchId"], message: "Choose the branch the goods arrived at." });
      if (v.challanDate && v.challanDate > today) ctx.addIssue({ code: "custom", path: ["challanDate"], message: "The challan date can't be after today." });
      const seen = new Set<string>();
      v.lines.forEach((l, i) => {
        const at = (field: string, message: string) => ctx.addIssue({ code: "custom", path: ["lines", i, field], message });
        if (l.mfgDate && l.expiryDate && l.expiryDate <= l.mfgDate) at("expiryDate", "The expiry date must be after the manufacturing date.");
        if (l.mfgDate && l.mfgDate > today) at("mfgDate", "The manufacturing date can't be after today.");
        const received = milli(l.receivedQty);
        const damaged = milli(l.damagedQty);
        if (received + milli(l.freeQty) + damaged <= 0n) at("receivedQty", "Enter a received, free or damaged quantity above 0 for this medicine.");
        if (damaged > received) at("damagedQty", "Damaged quantity can't be more than the quantity received.");
        if (milli(l.shortQty) > 0n && milli(l.excessQty) > 0n) at("excessQty", "A medicine can be short or excess, not both. Clear one of them.");
        if (l.itemId && l.batchNo.trim() && l.expiryDate) {
          const key = `${l.itemId}|${l.batchNo.trim().toLowerCase()}|${l.expiryDate}`;
          if (seen.has(key)) at("batchNo", "This medicine with the same batch and expiry is already on the note. Add its quantities to that line instead.");
          seen.add(key);
        }
      });
    });
}

export const goodsReceiptForm = goodsReceiptFormFor();
export type GoodsReceiptForm = z.input<typeof goodsReceiptForm>;
export type GoodsReceiptValues = z.output<typeof goodsReceiptForm>;

/** The cancel dialog: a reason, 1 to `reasonMax` characters (PURCHASE_GRN_REASON_INVALID). */
export function cancelGoodsReceiptFormFor(reasonMax: number = GRN_DEFAULT_REASON_MAX) {
  return z.object({ reason: z.string().trim().min(1, "Say why you are cancelling this goods received note.").max(reasonMax, `Use at most ${reasonMax} characters.`) });
}
export const cancelGoodsReceiptForm = cancelGoodsReceiptFormFor();
export type CancelGoodsReceiptForm = z.input<typeof cancelGoodsReceiptForm>;
