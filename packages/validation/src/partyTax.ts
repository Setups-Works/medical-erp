import { z } from "zod";

import { PAN_PATTERN } from "./fields";

/** Udyam registration number (PTY-23), like UDYAM-TN-00-0000001. */
export const UDYAM_PATTERN = /^UDYAM-[A-Z]{2}-[0-9]{2}-[0-9]{7}$/;
const MSME_SIZES = ["MICRO", "SMALL", "MEDIUM"];

/**
 * Income-tax and MSME details of a supplier or customer (PTY-22, PTY-23). Same rules as the API: a TDS section goes with
 * "tax is deducted"; a Udyam number with a micro, small or medium category; agreed days with micro or small. The longest
 * agreed period (the legal limit) is a tenant setting, so the API is the one that checks the upper end.
 */
export const partyTaxForm = z
  .object({
    pan: z.string().trim().toUpperCase().refine((v) => v === "" || PAN_PATTERN.test(v), "Enter a 10-character PAN like ABCDE1234F."),
    relatedParty: z.boolean(),
    tdsApplicable: z.boolean(),
    tdsSection: z.string(),
    msmeCategory: z.string(),
    udyamNo: z.string().trim().toUpperCase().refine((v) => v === "" || UDYAM_PATTERN.test(v), "Enter the Udyam number like UDYAM-TN-00-0000001."),
    msmeAgreementDays: z.string().trim().refine((v) => v === "" || (/^\d{1,2}$/.test(v) && Number(v) >= 1), "Enter a whole number of days, 1 or more."),
  })
  .superRefine((v, ctx) => {
    if (v.tdsApplicable && !v.tdsSection) ctx.addIssue({ code: "custom", path: ["tdsSection"], message: "Choose the TDS section." });
    if (v.udyamNo && !MSME_SIZES.includes(v.msmeCategory)) ctx.addIssue({ code: "custom", path: ["udyamNo"], message: "A Udyam number goes with a micro, small or medium category." });
    if (v.msmeAgreementDays && !["MICRO", "SMALL"].includes(v.msmeCategory)) ctx.addIssue({ code: "custom", path: ["msmeAgreementDays"], message: "Agreed days apply to micro and small suppliers." });
  });
export type PartyTaxFormValues = z.output<typeof partyTaxForm>;

/**
 * Reminders (PTY-21). Days before the due date, typed as "7, 3, 0": one to five whole numbers from 0 to 60. Optionally
 * repeat every N days after the due date (1 to 90). WhatsApp needs the customer's agreement ticked.
 */
export const partyReminderForm = z
  .object({
    days: z
      .string()
      .trim()
      .min(1, "Enter the days, like 7, 3, 0.")
      .refine((v) => {
        const parts = v.split(/[\s,]+/).filter(Boolean);
        return parts.length >= 1 && parts.length <= 5 && parts.every((p) => /^\d{1,2}$/.test(p) && Number(p) <= 60);
      }, "Enter 1 to 5 numbers from 0 to 60, like 7, 3, 0."),
    overdueEveryDays: z.string().trim().refine((v) => v === "" || (/^\d{1,2}$/.test(v) && Number(v) >= 1 && Number(v) <= 90), "Enter 1 to 90 days, or leave it empty."),
    viaInApp: z.boolean(),
    viaSms: z.boolean(),
    viaEmail: z.boolean(),
    viaWhatsapp: z.boolean(),
    whatsappOptIn: z.boolean(),
  })
  .superRefine((v, ctx) => {
    if (!v.viaInApp && !v.viaSms && !v.viaEmail && !v.viaWhatsapp) ctx.addIssue({ code: "custom", path: ["viaInApp"], message: "Choose at least one way to remind." });
    if (v.viaWhatsapp && !v.whatsappOptIn) ctx.addIssue({ code: "custom", path: ["whatsappOptIn"], message: "WhatsApp goes only to a customer who agreed. Tick that they agreed." });
  });
export type PartyReminderFormValues = z.output<typeof partyReminderForm>;

/** "7, 3, 0" to [7, 3, 0]. */
export const parseReminderDays = (text: string): number[] => text.split(/[\s,]+/).filter(Boolean).map(Number);
