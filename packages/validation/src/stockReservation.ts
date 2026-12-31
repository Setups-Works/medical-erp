/**
 * Stock reservation (INV-17): mirrors StockReservationService in marunthagam-api. A quantity is above 0 with up to 4 decimals; a reference is
 * up to 200 characters on one line; an expiry is empty or a date from today up to the API's limit of days ahead; a release reason is 3 to 200.
 */
import { z } from "zod";

export const RESERVE_QTY_PATTERN = /^(?!0+(\.0+)?$)[0-9]{1,8}(\.[0-9]{1,4})?$/;
const noControl = (v: string) => !/\p{Cc}/u.test(v);

export function reserveFormFor(today: string, maxDays = 90) {
  const limit = new Date(`${today}T00:00:00Z`);
  limit.setUTCDate(limit.getUTCDate() + maxDays);
  const last = limit.toISOString().slice(0, 10);
  return z.object({
    branchId: z.string().min(1, "Choose the branch."),
    itemId: z.string().min(1, "Choose the medicine."),
    qty: z.string().trim().regex(RESERVE_QTY_PATTERN, "Enter a quantity above 0 with up to 4 decimals."),
    reference: z.string().trim().max(200, "Use up to 200 characters.").refine(noControl, "Use one line."),
    expiresOn: z.string().refine((v) => v === "" || (/^\d{4}-\d{2}-\d{2}$/.test(v) && v >= today && v <= last), `Pick a date from today up to ${maxDays} days ahead, or leave it empty.`),
  });
}
export type ReserveForm = z.input<ReturnType<typeof reserveFormFor>>;

export const releaseReservationForm = z.object({
  reason: z.string().trim().min(3, "Give a reason of 3 to 200 characters.").max(200, "Give a reason of 3 to 200 characters.").refine(noControl, "A reason can't contain line breaks."),
});
