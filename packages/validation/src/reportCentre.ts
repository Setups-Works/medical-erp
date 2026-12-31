/**
 * Saved report filters (RPT-13). Mirrors ReportCentreService in marunthagam-api and the `report_saved_filter` table: a name of
 * 2 to 60 characters, an optional search of 2 to 100 characters, an optional date range (from not after to), and at
 * least one of them. Which of date range / search a report reads comes from the catalogue (never hard-coded here).
 * Same messages as the API.
 */
import { z } from "zod";

export const REPORT_FILTER_NAME_MIN = 2;
export const REPORT_FILTER_SEARCH_MIN = 2;

export const reportFilterNameMessage = (max: number) => `Enter a name of ${REPORT_FILTER_NAME_MIN} to ${max} characters.`;
export const reportFilterSearchMessage = (max: number) => `Search with ${REPORT_FILTER_SEARCH_MIN} to ${max} characters.`;
export const REPORT_RANGE_MESSAGE = "The start date can't be after the end date.";
export const REPORT_FILTER_EMPTY_MESSAGE = "Choose at least one thing to filter by.";

/** What the form holds as typed: ISO dates or "". Output: nulls for blanks. */
export function reportFilterForm(limits: { nameMax: number; searchMax: number }) {
  return z
    .object({
      reportCode: z.string().min(1, "Choose a report."),
      name: z
        .string()
        .trim()
        .refine((v) => v.length >= REPORT_FILTER_NAME_MIN && v.length <= limits.nameMax, reportFilterNameMessage(limits.nameMax)),
      from: z.string(),
      to: z.string(),
      search: z
        .string()
        .trim()
        .refine((v) => v === "" || (v.length >= REPORT_FILTER_SEARCH_MIN && v.length <= limits.searchMax), reportFilterSearchMessage(limits.searchMax)),
    })
    .superRefine((v, ctx) => {
      if (v.from && v.to && v.from > v.to) ctx.addIssue({ code: "custom", path: ["to"], message: REPORT_RANGE_MESSAGE });
      else if (!v.from && !v.to && !v.search) ctx.addIssue({ code: "custom", path: ["name"], message: REPORT_FILTER_EMPTY_MESSAGE });
    })
    .transform((v) => ({ reportCode: v.reportCode, name: v.name, from: v.from || null, to: v.to || null, search: v.search || null }));
}
