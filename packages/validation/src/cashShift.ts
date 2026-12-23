/**
 * Counter closing (POS-14): mirrors CashShiftService. The opening float is 0 or more with up to 2 decimals; a denomination count is a whole
 * number of notes or coins (empty means none), at most 1,000,000; the note is 3 to 200 characters on one line and is needed when the count
 * differs from the expected cash (the screen shows that before sending, the API enforces it).
 */
import { z } from "zod";

export const FLOAT_PATTERN = /^(0|[1-9][0-9]{0,7})(\.[0-9]{1,2})?$/;
export const NOTES_PATTERN = /^(0|[1-9][0-9]{0,6})$/;
const noControl = (v: string) => !/\p{Cc}/u.test(v);

export const openShiftForm = z.object({
  branchId: z.string().min(1, "Choose the counter."),
  openingFloat: z.string().trim().regex(FLOAT_PATTERN, "Enter the opening cash, 0 or more, with up to 2 decimals."),
});
export type OpenShiftForm = z.input<typeof openShiftForm>;

export const closeShiftForm = z.object({
  counts: z.record(z.string(), z.string().trim().refine((v) => v === "" || (NOTES_PATTERN.test(v) && Number(v) <= 1_000_000), "Enter a whole number, 0 to 1000000.")),
  note: z.string().trim().max(200, "Use up to 200 characters.").refine((v) => v === "" || v.length >= 3, "Write at least 3 characters.").refine(noControl, "Use one line."),
});
export type CloseShiftForm = z.input<typeof closeShiftForm>;
