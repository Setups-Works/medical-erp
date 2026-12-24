/**
 * Stock journal (IJX-02): mirrors StockJournalService in marunthagam-api. Quantities and MRP stay strings. The API checks every
 * rule again, including that a made batch does not expire after the earliest batch used.
 */
import { z } from "zod";
import { VOUCHER_MONEY_PATTERN, VOUCHER_QTY_MESSAGE, VOUCHER_QTY_PATTERN } from "./stockVoucher";

const nonZero = (v: string) => /[1-9]/.test(v);
const qty = z.string().trim().refine((v) => VOUCHER_QTY_PATTERN.test(v) && nonZero(v), VOUCHER_QTY_MESSAGE);

export function stockJournalFormFor(maxLines = 100) {
  const take = z.object({ batchId: z.string().min(1, "Choose a batch."), itemName: z.string().optional(), batchNo: z.string().optional(), qty });
  const make = z.object({
    itemId: z.string().min(1, "Choose a medicine."),
    itemName: z.string().optional(),
    batchNo: z.string().trim().min(1, "Enter the batch number.").max(40, "The batch number can be up to 40 characters."),
    expiry: z.string().min(1, "Enter the expiry date."),
    mrp: z.string().trim().refine((v) => VOUCHER_MONEY_PATTERN.test(v) && nonZero(v), "Enter the MRP, above 0, with up to 4 decimals."),
    qty,
  });
  return z.object({
    branchId: z.string().min(1, "Choose the branch."),
    notes: z.string().trim().max(300, "Notes can be up to 300 characters.").refine((v) => !/\p{Cc}/u.test(v), "Notes can't contain line breaks.").optional(),
    takes: z.array(take).min(1, "Choose at least one batch to take from.").max(maxLines),
    makes: z.array(make).min(1, "Add at least one pack to make.").max(maxLines),
  });
}
export type StockJournalForm = z.input<ReturnType<typeof stockJournalFormFor>>;
export type StockJournalValues = z.output<ReturnType<typeof stockJournalFormFor>>;
