/** Stock destruction record (CMP-14): mirrors StockDestructionService. Limits other than the text lengths come from the options endpoint (witness counts) and the candidates (quantity left). */
import { z } from "zod";

export const DESTRUCTION_LOCATION_MAX = 200;
export const DESTRUCTION_AGENCY_MAX = 120;
export const DESTRUCTION_NOTES_MAX = 300;
export const WITNESS_NAME_MAX = 100;
export const DESTRUCTION_QTY_PATTERN = /^\d{1,7}(\.\d{1,3})?$/;
export const DESTRUCTION_REASON_MIN = 3;
export const DESTRUCTION_REASON_MAX = 200;

export const destructionForm = z.object({
  adjustmentId: z.string().min(1, "Choose the write-off."),
  destroyedOn: z.string().regex(/^\d{4}-\d{2}-\d{2}$/, "Give the date it was destroyed."),
  reasonCode: z.string().min(1, "Choose why it was destroyed."),
  methodCode: z.string().min(1, "Choose how it was destroyed."),
  location: z.string().trim().min(1, "Say where it was destroyed.").max(DESTRUCTION_LOCATION_MAX, `Use up to ${DESTRUCTION_LOCATION_MAX} characters.`),
  agency: z.string().trim().max(DESTRUCTION_AGENCY_MAX, `Use up to ${DESTRUCTION_AGENCY_MAX} characters.`),
  notes: z.string().trim().max(DESTRUCTION_NOTES_MAX, `Use up to ${DESTRUCTION_NOTES_MAX} characters.`),
});

export const witnessName = z.string().trim().min(1, "Each witness needs a name.").max(WITNESS_NAME_MAX, `Use up to ${WITNESS_NAME_MAX} characters.`);
export const destructionQty = z.string().trim().regex(DESTRUCTION_QTY_PATTERN, "Enter a quantity, up to 3 decimals.");
export const destructionCancelForm = z.object({ reason: z.string().trim().min(DESTRUCTION_REASON_MIN, `Say why, in at least ${DESTRUCTION_REASON_MIN} characters.`).max(DESTRUCTION_REASON_MAX, `Use up to ${DESTRUCTION_REASON_MAX} characters.`) });
