/**
 * Stock inward / outward vouchers (IJX-01): mirrors StockVoucherService in marunthagam-api. Quantities, MRP and cost stay strings
 * (AGENTS.md rule 5). An inward line needs the medicine, a batch number, an expiry that is not past, an MRP and a quantity (cost
 * may be 0 for free goods); an outward line needs a batch of the branch and a quantity. The API checks every rule again.
 */
import { z } from "zod";

export const VOUCHER_QTY_PATTERN = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,3})?$/;
export const VOUCHER_QTY_MESSAGE = "Enter a quantity above 0 and below 100000, with up to 3 decimals.";
export const VOUCHER_MONEY_PATTERN = /^(0|[1-9][0-9]{0,9})(\.[0-9]{1,4})?$/;
export const VOUCHER_MONEY_MESSAGE = "Enter an amount with up to 4 decimals.";
const noControl = (v: string) => !/\p{Cc}/u.test(v);
const nonZero = (v: string) => /[1-9]/.test(v);
const today = () => {
  const n = new Date();
  return `${n.getFullYear()}-${String(n.getMonth() + 1).padStart(2, "0")}-${String(n.getDate()).padStart(2, "0")}`;
};

const text = (max: number, label: string) => z.string().trim().max(max, `${label} can be up to ${max} characters.`).refine(noControl, `${label} can't contain line breaks.`).optional();

export function stockVoucherFormFor(maxLines = 200) {
  const line = z.object({
    itemId: z.string().optional(),
    itemName: z.string().optional(),
    batchId: z.string().optional(),
    batchNo: z.string().trim().optional(),
    expiry: z.string().trim().optional(),
    mrp: z.string().trim().optional(),
    unitCost: z.string().trim().optional(),
    qty: z.string().trim().refine((v) => VOUCHER_QTY_PATTERN.test(v) && nonZero(v), VOUCHER_QTY_MESSAGE),
  });
  return z
    .object({
      branchId: z.string().min(1, "Choose the branch."),
      direction: z.enum(["IN", "OUT"]),
      reasonCode: z.string().min(1, "Choose the reason."),
      partyName: text(200, "The name"),
      reference: text(60, "The reference"),
      notes: text(300, "Notes"),
      lines: z.array(line).min(1, "Add at least one medicine.").max(maxLines, `A voucher can have at most ${maxLines} lines.`),
    })
    .superRefine((v, ctx) => {
      const seen = new Set<string>();
      v.lines.forEach((l, i) => {
        const add = (path: string, message: string) => ctx.addIssue({ code: "custom", path: ["lines", i, path], message });
        if (v.direction === "IN") {
          if (!l.itemId) add("itemId", "Choose a medicine.");
          if (!l.batchNo) add("batchNo", "Enter the batch number.");
          else if (l.batchNo.length > 40) add("batchNo", "The batch number can be up to 40 characters.");
          if (!l.expiry) add("expiry", "Enter the expiry date.");
          else if (l.expiry < today()) add("expiry", "Expired stock can't be received. Check the expiry date.");
          if (!l.mrp || !VOUCHER_MONEY_PATTERN.test(l.mrp) || !nonZero(l.mrp)) add("mrp", "Enter the MRP, above 0, with up to 4 decimals.");
          if (l.unitCost && !VOUCHER_MONEY_PATTERN.test(l.unitCost)) add("unitCost", VOUCHER_MONEY_MESSAGE);
          const key = `${l.itemId}|${l.batchNo}|${l.expiry}|${l.mrp}`;
          if (l.itemId && seen.has(key)) add("batchNo", "This batch is already on the voucher. Change its quantity instead.");
          seen.add(key);
        } else {
          if (!l.batchId) add("batchId", "Choose a batch.");
          else if (seen.has(l.batchId)) add("batchId", "This batch is already on the voucher. Change its quantity instead.");
          seen.add(l.batchId ?? "");
        }
      });
    });
}
export type StockVoucherForm = z.input<ReturnType<typeof stockVoucherFormFor>>;
export type StockVoucherValues = z.output<ReturnType<typeof stockVoucherFormFor>>;

export const voucherReverseForm = z.object({
  reason: z.string().trim().min(3, "Give a reason of 3 to 200 characters.").max(200, "Give a reason of 3 to 200 characters.").refine(noControl, "A reason can't contain line breaks."),
});
