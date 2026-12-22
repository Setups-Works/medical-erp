/**
 * Cheque management (ACC-16): mirrors ChequeService. A book is 1 to maxLeaves leaf numbers (1 to 999999999); a cheque has a payee (up to 100 characters), an amount
 * above 0 with up to 2 decimals and a date from today up to maxPostDatedDays ahead; a layout's measures are mm with up to 2 decimals inside the leaf.
 */
import { z } from "zod";

export const CHEQUE_PAYEE_MAX = 100;
export const CHEQUE_REASON_MAX = 200;
export const AMOUNT_PATTERN = /^\d{1,13}(\.\d{1,2})?$/;
export const MM_PATTERN = /^\d{1,3}(\.\d{1,2})?$/;

export const chequeBookForm = z
  .object({
    bankAccountId: z.string().min(1, "Choose the bank account."),
    formatId: z.string().min(1, "Choose the cheque format."),
    fromNo: z.string().regex(/^\d{1,9}$/, "Enter the first cheque number."),
    toNo: z.string().regex(/^\d{1,9}$/, "Enter the last cheque number."),
  })
  .superRefine((v, ctx) => {
    if (/^\d{1,9}$/.test(v.fromNo) && /^\d{1,9}$/.test(v.toNo) && Number(v.toNo) < Number(v.fromNo)) ctx.addIssue({ code: "custom", path: ["toNo"], message: "The last number can't be below the first." });
  });
export type ChequeBookForm = z.input<typeof chequeBookForm>;

export const chequeIssueForm = z.object({
  payee: z.string().trim().min(1, "Enter the payee's name.").max(CHEQUE_PAYEE_MAX, `Use up to ${CHEQUE_PAYEE_MAX} characters.`),
  amount: z.string().trim().regex(AMOUNT_PATTERN, "Enter an amount with up to 2 decimals.").refine((v) => Number(v) > 0, "Enter an amount above 0."),
  chequeDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/, "Choose the cheque date."),
  memo: z.string().trim().max(200, "Use up to 200 characters."),
});
export type ChequeIssueForm = z.input<typeof chequeIssueForm>;

export const chequeReasonForm = z.object({ reason: z.string().trim().min(1, "Say why.").max(CHEQUE_REASON_MAX, `Use up to ${CHEQUE_REASON_MAX} characters.`) });

const mm = z.string().trim().regex(MM_PATTERN, "Enter mm, up to 2 decimals.");
export const chequeFormatForm = z.object({
  name: z.string().trim().min(1, "Enter a name.").max(80, "Use up to 80 characters."),
  widthMm: mm, heightMm: mm, dateX: mm, dateY: mm, payeeX: mm, payeeY: mm, wordsX: mm, wordsY: mm, amountX: mm, amountY: mm, crossingX: mm, crossingY: mm,
  dateFormat: z.string().min(1, "Choose how the date is printed."),
});
export type ChequeFormatForm = z.input<typeof chequeFormatForm>;

/** The cheque date as printed: DDMMYYYY, DD-MM-YYYY or DD/MM/YYYY from yyyy-MM-dd. */
export function chequeDateText(iso: string, format: string): string {
  const [y = "", m = "", d = ""] = iso.split("-");
  return format === "DD-MM-YYYY" ? `${d}-${m}-${y}` : format === "DD/MM/YYYY" ? `${d}/${m}/${y}` : `${d}${m}${y}`;
}
