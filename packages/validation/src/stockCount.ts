/**
 * Stock count (INV-09): mirrors StockCountService in marunthagam-api. A counted quantity is empty (not counted) or 0 or more, below 100000,
 * with up to 3 decimals; a cycle count names 1 to the API's limit of medicines; a cancel reason is 3 to 200 characters.
 */
import { z } from "zod";

export const COUNT_QTY_PATTERN = /^(0|[1-9][0-9]{0,4})(\.[0-9]{1,3})?$/;
export const COUNT_QTY_MESSAGE = "Enter 0 or more and below 100000, with up to 3 decimals.";
const noControl = (v: string) => !/\p{Cc}/u.test(v);

export const countedQtyField = z.string().trim().refine((v) => v === "" || COUNT_QTY_PATTERN.test(v), COUNT_QTY_MESSAGE);

export function newCountFormFor(maxItems = 200) {
  return z
    .object({
      branchId: z.string().min(1, "Choose the branch."),
      scope: z.enum(["ALL", "ITEMS"]),
      itemIds: z.array(z.string()).max(maxItems, `Choose at most ${maxItems} medicines.`),
      notes: z.string().trim().max(300, "Notes can be up to 300 characters.").refine(noControl, "Notes can't contain line breaks.").optional(),
    })
    .refine((v) => v.scope === "ALL" || v.itemIds.length > 0, { path: ["itemIds"], message: "Choose the medicines to count." });
}
export type NewCountForm = z.input<ReturnType<typeof newCountFormFor>>;

export const countCancelForm = z.object({
  reason: z.string().trim().min(3, "Give a reason of 3 to 200 characters.").max(200, "Give a reason of 3 to 200 characters.").refine(noControl, "A reason can't contain line breaks."),
});
