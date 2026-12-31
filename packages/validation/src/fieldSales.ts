import { z } from "zod";
import { TRADE_QTY_MESSAGE, isTradeQty } from "./trade";

// ---------------------------------------------------------------- field sales (MOB-02): mirrors FieldSalesController in marunthagam-api

export const FIELD_NOTES_MAX = 300;
const notes = z.string().trim().max(FIELD_NOTES_MAX, `Use up to ${FIELD_NOTES_MAX} characters.`);

export const fieldOrderForm = z.object({
  notes,
  expectedDate: z.string(),
  lines: z.array(z.object({ itemId: z.string().min(1), qty: z.string().refine(isTradeQty, TRADE_QTY_MESSAGE) })).min(1, "Add at least one medicine to the order."),
});

/** A visit that ended without an order. */
export const fieldOutcomeForm = z.object({ outcome: z.string().min(1, "Choose how the visit ended."), notes });
export type FieldOutcomeValues = z.infer<typeof fieldOutcomeForm>;
