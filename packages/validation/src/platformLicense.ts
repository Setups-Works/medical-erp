import { z } from "zod";

/** License console (LIC-02, LIC-08): the same rules as meno-api and the database. */
const GSTIN = /^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/;
const limit = z.string().trim().refine((v) => v === "" || (/^[0-9]{1,7}$/.test(v) && Number(v) >= 1 && Number(v) <= 1_000_000), "Use a whole number from 1, or leave it empty.");
const reason = z.string().trim().min(3, "Give a reason of 3 to 300 characters.").max(300, "Give a reason of 3 to 300 characters.");

export const licenseIssueForm = z
  .object({
    buyerName: z.string().trim().min(1, "Enter the buyer's name.").max(200),
    buyerEmail: z.string().trim().max(254).regex(/^[^@\s]+@[^@\s]+\.[^@\s]+$/, "Enter a valid email address."),
    buyerPhone: z.string().trim().refine((v) => v === "" || /^[6-9][0-9]{9}$/.test(v), "Enter a 10-digit mobile number."),
    buyerGstin: z.string().trim().toUpperCase().refine((v) => v === "" || GSTIN.test(v), "Enter a 15-character GSTIN, or leave it empty."),
    planId: z.string().min(1, "Choose a plan."),
    startsAt: z.string(),
    expiresAt: z.string(),
    trial: z.boolean(),
    maxUsers: limit,
    maxBranches: limit,
    maxDevices: limit,
    notes: z.string().trim().max(500, "Notes can be up to 500 characters."),
    sendEmail: z.boolean(),
  })
  .refine((v) => !v.trial || v.expiresAt !== "", { message: "Enter the date the trial ends.", path: ["expiresAt"] })
  .refine((v) => !v.startsAt || !v.expiresAt || v.expiresAt >= v.startsAt, { message: "The end date can't be before the start date.", path: ["expiresAt"] });
export type LicenseIssueValues = z.infer<typeof licenseIssueForm>;

export const licenseReasonForm = z.object({ reason, expiresAt: z.string(), planId: z.string(), tenantId: z.string() });
export type LicenseReasonValues = z.infer<typeof licenseReasonForm>;
