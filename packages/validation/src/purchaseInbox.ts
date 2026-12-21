import { z } from "zod";

export const INBOX_INVOICE_NO_MAX = 40;

/** A waiting emailed bill: who sent it, and its number and date where the file doesn't say (same rules as the API). */
export const inboxReviewForm = z.object({
  supplierId: z.string().min(1, "Choose a supplier."),
  invoiceNo: z.string().trim().max(INBOX_INVOICE_NO_MAX, `Keep the invoice number under ${INBOX_INVOICE_NO_MAX} characters.`),
  invoiceDate: z.string().regex(/^(\d{4}-\d{2}-\d{2})?$/, "Enter the invoice date."),
});
export type InboxReviewForm = z.infer<typeof inboxReviewForm>;
