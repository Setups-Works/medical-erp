/**
 * Invoice from an order (WHS-02): mirrors OrderFulfilmentService. Each row is a batch with the paid and free quantity to invoice now:
 * 0 or more with up to 3 decimals, below 100000, and at least one row with something in it; the pharmacist on duty is required.
 */
import { z } from "zod";

export const INVOICE_QTY_PATTERN = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,3})?$/;
const qty = z.string().trim().refine((v) => v === "" || INVOICE_QTY_PATTERN.test(v), "Enter 0 or more with up to 3 decimals.");

export const orderInvoiceForm = z.object({
  pharmacistId: z.string().min(1, "Choose the pharmacist on duty."),
  rows: z
    .array(z.object({ orderLineId: z.string().min(1), batchId: z.string().min(1), qty, freeQty: qty }))
    .refine((rows) => rows.some((r) => Number(r.qty || 0) > 0 || Number(r.freeQty || 0) > 0), "Enter a quantity for at least one batch."),
});
export type OrderInvoiceForm = z.input<typeof orderInvoiceForm>;
