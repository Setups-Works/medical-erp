/**
 * Filters of the Schedule H / H1 register page (/compliance/registers/h1, CMP-01, RPT-09). Mirrors
 * ScheduleRegisterController, ScheduleRegisterRules and the same words as marunthagam-api; the limits (shortest search, longest
 * date range) come from the API's options, never from this file. That the schedule is one the register offers, and that
 * the branch is the person's own, are the API's answers.
 */
import { z } from "zod";
import { prescriptionAccessPurposes } from "./prescriptions";

export const REGISTER_MESSAGES = {
  purpose: "Choose a purpose for viewing prescription data.",
  schedule: "Choose a schedule from the register list.",
  date: "Enter a valid date.",
  rangeOrder: "The start date must be on or before the end date.",
  branch: "Choose a branch you work at.",
  searchLong: "Search text must be 100 characters or fewer.",
} as const;

export type RegisterLimits = { searchMinChars: number; maxRangeDays: number };

const DATE = /^\d{4}-\d{2}-\d{2}$/;
const DAY_MS = 86_400_000;

/** Days from `from` to `to` counting both ends; dates are calendar days, so UTC parsing avoids daylight-saving drift. */
export const inclusiveDays = (from: string, to: string) => Math.round((Date.parse(`${to}T00:00:00Z`) - Date.parse(`${from}T00:00:00Z`)) / DAY_MS) + 1;

export const scheduleRegisterFilter = (limits: RegisterLimits) =>
  z
    .object({
      purpose: z.enum(prescriptionAccessPurposes, { message: REGISTER_MESSAGES.purpose }),
      schedule: z.string().trim().min(1, REGISTER_MESSAGES.schedule).max(50, REGISTER_MESSAGES.schedule),
      from: z.string().regex(DATE, REGISTER_MESSAGES.date).or(z.literal("")),
      to: z.string().regex(DATE, REGISTER_MESSAGES.date).or(z.literal("")),
      branchId: z.string().uuid(REGISTER_MESSAGES.branch).or(z.literal("")),
      q: z
        .string()
        .transform((v) => v.trim().replace(/\s+/g, " "))
        .pipe(z.string().max(100, REGISTER_MESSAGES.searchLong))
        .refine((v) => v === "" || v.length >= limits.searchMinChars, `Type at least ${limits.searchMinChars} characters to search.`),
    })
    .superRefine((value, ctx) => {
      if (value.from && value.to) {
        if (value.from > value.to) ctx.addIssue({ code: "custom", path: ["to"], message: REGISTER_MESSAGES.rangeOrder });
        else if (inclusiveDays(value.from, value.to) > limits.maxRangeDays) ctx.addIssue({ code: "custom", path: ["to"], message: `Choose a date range of ${limits.maxRangeDays} days or fewer.` });
      }
    });

export type ScheduleRegisterFilter = z.input<ReturnType<typeof scheduleRegisterFilter>>;
