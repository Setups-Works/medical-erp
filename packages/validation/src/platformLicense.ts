import { z } from "zod";

/** License console (LIC-02, LIC-08): the same rules as marunthagam-api and the database. */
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

/** LIC-11: Marunthagam's own GST details, and one invoice. */
export const billingProfileForm = z
  .object({
    effectiveFrom: z.string(),
    legalName: z.string().trim().min(1, "Enter the legal name.").max(200),
    address: z.string().trim().min(5, "Enter the address.").max(500),
    gstin: z.string().trim().toUpperCase().regex(GSTIN, "Enter a 15-character GSTIN."),
    sacCode: z.string().trim().regex(/^[0-9]{6,8}$/, "Enter the 6 to 8 digit service code."),
    gstRate: z.string().trim().refine((v) => /^[0-9]{1,3}(\.[0-9]{1,2})?$/.test(v) && Number(v) <= 100, "Enter a percentage from 0 to 100."),
    invoicePrefix: z.string().trim().toUpperCase().regex(/^[A-Z0-9]{1,4}$/, "1 to 4 letters or digits."),
    creditPrefix: z.string().trim().toUpperCase().regex(/^[A-Z0-9]{1,4}$/, "1 to 4 letters or digits."),
  })
  .refine((v) => v.invoicePrefix !== v.creditPrefix, { message: "Use a different prefix for credit notes.", path: ["creditPrefix"] });
export type BillingProfileValues = z.infer<typeof billingProfileForm>;

export const licenseInvoiceForm = z
  .object({
    amount: z.string().trim().regex(/^[0-9]{1,12}(\.[0-9]{1,2})?$/, "Enter an amount with up to 2 decimals.").refine((v) => /[1-9]/.test(v), "Enter an amount above zero."),
    buyerAddress: z.string().trim().min(5, "Enter the buyer's address.").max(500),
    buyerGstin: z.string().trim().toUpperCase().refine((v) => v === "" || GSTIN.test(v), "Enter a 15-character GSTIN, or leave it empty."),
    buyerStateCode: z.string(),
    sendEmail: z.boolean(),
  })
  .refine((v) => v.buyerGstin !== "" || v.buyerStateCode !== "", { message: "Choose the buyer's state.", path: ["buyerStateCode"] });
export type LicenseInvoiceValues = z.infer<typeof licenseInvoiceForm>;
