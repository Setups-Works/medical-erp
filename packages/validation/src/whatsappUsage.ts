import { z } from "zod";

// WhatsApp usage and cost (NTF-08). The same rules as the API's checks and the database constraints.
const DECIMAL = /^\d{1,9}(\.\d{1,4})?$/;
const CATEGORY = z.enum(["UTILITY", "MARKETING", "AUTHENTICATION", "SERVICE"], { message: "Choose a category from the list." });
const STATUS = z.enum(["DRAFT", "PENDING", "APPROVED", "REJECTED", "PAUSED"], { message: "Choose a status from the list." });

export const whatsappTemplateForm = z
  .object({
    name: z.string().trim().regex(/^[a-z0-9_]{1,80}$/, "Use lower-case letters, digits and underscores, up to 80 characters."),
    language: z.string().trim().regex(/^[a-z]{2}(_[A-Z]{2})?$/, "Enter a language code such as en or en_US."),
    category: CATEGORY,
    status: STATUS,
    rejectionReason: z.string().trim().max(200, "Use at most 200 characters."),
    body: z.string().trim().max(1024, "Use at most 1024 characters.").optional(),
  })
  .refine((v) => v.rejectionReason === "" || v.status === "REJECTED", { path: ["rejectionReason"], message: "A reason belongs only to a rejected template." });

export const whatsappRateForm = z.object({
  category: CATEGORY,
  rate: z.string().trim().regex(DECIMAL, "Enter the rate per message, up to 4 decimals.").refine((v) => Number(v) <= 1000, "Enter at most 1000."),
  effectiveFrom: z.string().trim().regex(/^\d{4}-\d{2}-\d{2}$/, "Choose the date it starts."),
});

export const whatsappCapForm = z.object({
  monthlyMessages: z.string().trim().regex(/^\d{1,8}$/, "Enter 0 (no cap) or a whole number.").refine((v) => Number(v) <= 10_000_000, "Enter at most 10,000,000."),
  monthlyCost: z.string().trim().regex(DECIMAL, "Enter 0 (no cap) or an amount.").refine((v) => Number(v) <= 100_000_000, "Enter at most 100,000,000."),
  alertPercent: z.string().trim().regex(/^\d{1,3}$/, "Enter a percentage from 1 to 100.").refine((v) => Number(v) >= 1 && Number(v) <= 100, "Enter a percentage from 1 to 100."),
});
