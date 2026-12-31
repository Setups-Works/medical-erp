import { z } from "zod";
import { SALES_RETURN_LINES_MESSAGE, SALES_RETURN_QTY_MESSAGE, SALES_RETURN_QTY_PATTERN, SALES_RETURN_REASON_MESSAGE, isUnreturned, type SalesReturnLimits } from "./salesReturn";

/** A return without the bill (RET-09). The API decides what may come back; the form carries what it said was available. */
export function noBillReturnFormFor(limits: SalesReturnLimits = {}) {
  const maxLines = limits.maxLines ?? 200;
  const notesMax = limits.notesMaxLength ?? 500;
  return z.object({
    customerName: z.string().trim().min(1, "Write who brought it back: there is no bill to show it.").max(200, "A name can be up to 200 characters."),
    reasonCode: z.string().min(1, SALES_RETURN_REASON_MESSAGE),
    notes: z.string().max(notesMax, `Notes can be up to ${notesMax} characters.`),
    sealed: z.boolean().refine((v) => v, "Without the bill, only a sealed pack can come back."),
    lines: z
      .array(
        z
          .object({ batchId: z.string().min(1), itemName: z.string(), batchNo: z.string(), available: z.string(), refundEach: z.string(), qty: z.string().trim(), restockState: z.string().min(1, "Choose what happens to the stock.") })
          .superRefine((l, ctx) => {
            if (!SALES_RETURN_QTY_PATTERN.test(l.qty) || isUnreturned(l.qty)) return void ctx.addIssue({ code: "custom", path: ["qty"], message: SALES_RETURN_QTY_MESSAGE });
            // Number() only to compare two short quantities; it is never sent or summed.
            if (Number(l.qty) > Number(l.available)) ctx.addIssue({ code: "custom", path: ["qty"], message: `Only ${Number(l.available)} can come back without the bill.` });
          }),
      )
      .min(1, SALES_RETURN_LINES_MESSAGE)
      .max(maxLines, `A return can have at most ${maxLines} lines. Split it into two returns.`),
  });
}

export type NoBillReturnForm = z.input<ReturnType<typeof noBillReturnFormFor>>;
export type NoBillReturnValues = z.output<ReturnType<typeof noBillReturnFormFor>>;
