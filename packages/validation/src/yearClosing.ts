/** Financial year closing (PLT-04): mirrors YearClosingService. A closing note is up to 200 characters; reopening needs a reason of 3 to 200 characters. */
import { z } from "zod";

export const YEAR_NOTE_MAX = 200;
export const YEAR_REASON_MIN = 3;
export const YEAR_REASON_MAX = 200;

export const yearCloseForm = z.object({ note: z.string().trim().max(YEAR_NOTE_MAX, `Use up to ${YEAR_NOTE_MAX} characters.`) });
export const yearReopenForm = z.object({ reason: z.string().trim().min(YEAR_REASON_MIN, `Say why, in at least ${YEAR_REASON_MIN} characters.`).max(YEAR_REASON_MAX, `Use up to ${YEAR_REASON_MAX} characters.`) });
