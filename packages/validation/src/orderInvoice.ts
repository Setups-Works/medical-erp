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

/**
 * Invoice from delivery challans: mirrors ChallanInvoiceService. The batches of each order line must add up to exactly the paid and
 * free quantity the challans carried: `sent` is what they carried.
 */
const thousandths = (v: string) => Math.round(Number(v || 0) * 1000);
export const challanInvoiceForm = (sent: { orderLineId: string; itemName: string; qty: string; freeQty: string }[]) =>
  orderInvoiceForm.superRefine((f, ctx) => {
    for (const s of sent) {
      const of = (k: "qty" | "freeQty") => f.rows.filter((r) => r.orderLineId === s.orderLineId).reduce((n, r) => n + thousandths(r[k]), 0);
      if (of("qty") !== thousandths(s.qty) || of("freeQty") !== thousandths(s.freeQty))
        ctx.addIssue({ code: "custom", path: ["rows"], message: `${s.itemName}: the challans carried ${s.qty}${thousandths(s.freeQty) > 0 ? ` and ${s.freeQty} free` : ""}. The batches must add up to exactly that.` });
    }
  });
