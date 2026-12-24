import { z } from "zod";

// ---------------------------------------------------------------- sub-stockists (WHS-18): mirrors SubStockistRules in marunthagam-api

export const SUB_QTY_PATTERN = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,3})?$/;
export const SUB_QTY_MESSAGE = "Enter a quantity below 1,00,000 with up to 3 decimals.";
export const SUB_RATE_PATTERN = /^(0|[1-9][0-9]{0,5})(\.[0-9]{1,2})?$/;
export const SUB_RATE_MESSAGE = "Enter a rate below 10,00,000 with up to 2 decimals.";
export const SUB_PERCENT_PATTERN = /^(0|[1-9][0-9]?|100)(\.[0-9]{1,2})?$/;
export const SUB_PERCENT_MESSAGE = "Enter a percent from 0 to 100 with up to 2 decimals.";
export const SUB_TERRITORY_MAX = 100;
export const SUB_NOTES_MAX = 500;
export const SUB_SOLD_TO_MAX = 150;
export const SUB_REFERENCE_MAX = 40;
export const SUB_BATCH_MAX = 40;
export const SUB_REASON_MAX = 200;
export const SUB_MAX_LINES = 200;

const text = (max: number) => z.string().trim().max(max, `Use up to ${max} characters.`);
/** Text-checked first, so Number() only ever compares a well-formed percent. It is never used as money. */
const percent = (v: string) => v === "" || (SUB_PERCENT_PATTERN.test(v) && Number(v) <= 100);

export const subStockistForm = z.object({
  customerId: z.string().min(1, "Choose a retailer."),
  startDate: z.string().min(1, "Choose the start date."),
  commissionPercent: z.string().trim().refine(percent, SUB_PERCENT_MESSAGE),
  territory: text(SUB_TERRITORY_MAX),
  notes: text(SUB_NOTES_MAX),
  active: z.boolean(),
});
export type SubStockistValues = z.infer<typeof subStockistForm>;

export const subStockistSaleForm = z.object({
  docDate: z.string().min(1, "Choose the date."),
  soldTo: text(SUB_SOLD_TO_MAX).min(1, "Enter who they sold to."),
  reference: text(SUB_REFERENCE_MAX),
  notes: text(SUB_NOTES_MAX),
  lines: z
    .array(
      z
        .object({
          itemId: z.string().min(1, "Choose a medicine."),
          batchNo: text(SUB_BATCH_MAX),
          qty: z.string().trim().regex(SUB_QTY_PATTERN, SUB_QTY_MESSAGE),
          freeQty: z.string().trim().refine((v) => v === "" || SUB_QTY_PATTERN.test(v), SUB_QTY_MESSAGE),
          rate: z.string().trim().regex(SUB_RATE_PATTERN, SUB_RATE_MESSAGE),
        })
        .refine((l) => /[1-9]/.test(l.qty) || /[1-9]/.test(l.freeQty), { path: ["qty"], message: "Enter a quantity or a free quantity." }),
    )
    .min(1, "Add at least one medicine.")
    .max(SUB_MAX_LINES, `Use up to ${SUB_MAX_LINES} medicines.`),
});
export type SubStockistSaleValues = z.infer<typeof subStockistSaleForm>;

export const subStockistSettleForm = z
  .object({
    from: z.string().min(1, "Choose the first day."),
    to: z.string().min(1, "Choose the last day."),
    creditNoteNo: text(SUB_REFERENCE_MAX),
    creditNoteDate: z.string(),
    notes: text(SUB_NOTES_MAX),
  })
  .superRefine((v, ctx) => {
    if (v.from && v.to && v.to < v.from) ctx.addIssue({ code: z.ZodIssueCode.custom, path: ["to"], message: "The last day can't be before the first day." });
    if (v.creditNoteNo && !v.creditNoteDate) ctx.addIssue({ code: z.ZodIssueCode.custom, path: ["creditNoteDate"], message: "Choose the credit note's date." });
  });
export type SubStockistSettleValues = z.infer<typeof subStockistSettleForm>;
