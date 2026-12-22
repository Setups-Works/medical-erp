/** Notify when available (CRM-11): mirrors StockRequestService. */
import { z } from "zod";

export const STOCK_REQUEST_NOTE_MAX = 200;
export const STOCK_REQUEST_QTY_PATTERN = /^\d{1,7}(\.\d{1,3})?$/;
export const STOCK_REQUEST_REASON_MIN = 3;

export const stockRequestForm = z.object({
  branchId: z.string().min(1, "Choose the branch."),
  customerId: z.string().min(1, "Choose the customer."),
  itemId: z.string().min(1, "Choose the medicine."),
  qty: z.string().trim().regex(STOCK_REQUEST_QTY_PATTERN, "Enter the quantity wanted, up to 3 decimals.").refine((v) => /[1-9]/.test(v), "The quantity must be above zero."),
  note: z.string().trim().max(STOCK_REQUEST_NOTE_MAX, `Use up to ${STOCK_REQUEST_NOTE_MAX} characters.`),
});

export const stockRequestCancelForm = z.object({ reason: z.string().trim().min(STOCK_REQUEST_REASON_MIN, `Say why, in at least ${STOCK_REQUEST_REASON_MIN} characters.`).max(STOCK_REQUEST_NOTE_MAX, `Use up to ${STOCK_REQUEST_NOTE_MAX} characters.`) });
