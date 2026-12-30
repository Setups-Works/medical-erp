import { z } from "zod";

export const prescriptionAccessPurposes = ["DISPENSING", "CUSTOMER_REQUEST", "LEGAL_INSPECTION", "PHARMACY_AUDIT", "OTHER"] as const;

/** One supply on the register (Rule 65(3)): every particular is needed once a drug is listed. Quantity stays text in the form. */
export const prescriptionLine = z.object({
  drugName: z.string().trim().min(1, "Enter the drug name.").max(200, "The drug name must be 200 characters or fewer."),
  quantity: z
    .string()
    .trim()
    .regex(/^\d{1,7}(\.\d{1,4})?$/, "Enter the quantity, up to 4 decimals.")
    .refine((v) => Number(v) > 0 && Number(v) <= 1_000_000, "The quantity must be above 0 and at most 1000000."),
  manufacturer: z.string().trim().min(1, "Enter the manufacturer.").max(200, "The manufacturer must be 200 characters or fewer."),
  batchNo: z.string().trim().min(1, "Enter the batch number.").max(60, "The batch number must be 60 characters or fewer."),
  expiryDate: z.string().regex(/^\d{4}-\d{2}-\d{2}$/, "Enter the expiry date."),
});

export type PrescriptionLine = z.infer<typeof prescriptionLine>;

export const prescriptionCapture = z
  .object({
    branchId: z.string().uuid("Choose a branch you work at."),
    invoiceId: z.string().uuid("Choose an invoice.").optional().or(z.literal("")),
    invoiceNumber: z.string().trim().max(40, "The invoice number must be 40 characters or fewer.").optional(),
    schedule: z.string().trim().min(1, "Choose a drug schedule.").max(50, "The schedule code must be 50 characters or fewer."),
    rxNumber: z.string().trim().max(80, "The prescription number must be 80 characters or fewer.").optional(),
    rxDate: z.string().regex(/^$|^\d{4}-\d{2}-\d{2}$/, "Enter a valid prescription date.").optional(),
    patientName: z.string().trim().min(1, "Enter the patient name.").max(120, "The patient name must be 120 characters or fewer."),
    doctorId: z.string().uuid("Choose a doctor from your doctor list.").optional().or(z.literal("")),
    patientAddress: z.string().trim().max(300, "The patient address must be 300 characters or fewer.").optional(),
    lines: z.array(prescriptionLine).max(50, "A prescription can list at most 50 drugs.").optional(),
  })
  .superRefine((value, ctx) => {
    // The invoice number is the sales record's own; typed text without an invoice has nothing to attach to.
    if (!value.invoiceId && value.invoiceNumber?.trim()) {
      ctx.addIssue({ code: "custom", path: ["invoiceId"], message: "Choose the invoice, or leave the invoice number blank." });
    }
  });

export const prescriptionAccess = z.object({
  purpose: z.enum(prescriptionAccessPurposes, { message: "Choose a purpose for viewing prescription data." }),
});

export type PrescriptionCapture = z.infer<typeof prescriptionCapture>;

/** Linking a captured prescription to a posted sale (POS-06). The number on the record is the sale's own, never typed. */
export const prescriptionInvoiceLink = z.object({
  invoiceId: z.string().uuid("Choose the sale to link."),
});

/** Taking a prescription off a sale it was linked to by mistake (InvoiceUnlinkRequest). */
export const prescriptionInvoiceUnlink = z.object({
  reason: z
    .string()
    .transform((v) => v.trim().replace(/\s+/g, " "))
    .pipe(z.string().min(3, "Give a reason of at least 3 characters.").max(200, "Keep the reason within 200 characters.")),
});

export type PrescriptionInvoiceLink = z.infer<typeof prescriptionInvoiceLink>;
