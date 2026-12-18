import { z } from "zod";

// ---------------------------------------------------------------- customer history filter (CRM-01, /crm/customers/[id])

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

/** The API's own words for a period the wrong way round (PARTY_HISTORY_RANGE_INVALID). */
export const CUSTOMER_HISTORY_RANGE_MESSAGE = "The 'from' date can't be after the 'to' date.";
export const CUSTOMER_HISTORY_DATE_MESSAGE = "Pick a date.";

const day = z
  .string()
  .trim()
  .refine((v) => v === "" || ISO_DATE.test(v), CUSTOMER_HISTORY_DATE_MESSAGE);

/** The date filter of the Bills and Returns lists: both ends blank or a yyyy-MM-dd day (inclusive), `from` not after `to`. */
export const customerHistoryFilter = z.object({ from: day, to: day }).superRefine((v, ctx) => {
  if (ISO_DATE.test(v.from) && ISO_DATE.test(v.to) && v.from > v.to) {
    ctx.addIssue({ code: "custom", path: ["from"], message: CUSTOMER_HISTORY_RANGE_MESSAGE });
  }
});
export type CustomerHistoryFilterValues = z.input<typeof customerHistoryFilter>;
