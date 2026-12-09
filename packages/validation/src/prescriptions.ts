import { z } from "zod";

export const prescriptionAccessPurposes = ["DISPENSING", "CUSTOMER_REQUEST", "LEGAL_INSPECTION", "PHARMACY_AUDIT", "OTHER"] as const;

export const prescriptionCapture = z
  .object({
    branchId: z.string().uuid("Choose a branch you work at."),
    invoiceId: z.string().uuid("Choose an invoice.").optional().or(z.literal("")),
    invoiceNumber: z.string().trim().max(40, "The invoice number must be 40 characters or fewer.").optional(),
    schedule: z.string().trim().min(1, "Choose a drug schedule.").max(50, "The schedule code must be 50 characters or fewer."),
    rxNumber: z.string().trim().max(80, "The prescription number must be 80 characters or fewer.").optional(),
    rxDate: z.string().regex(/^$|^\d{4}-\d{2}-\d{2}$/, "Enter a valid prescription date.").optional(),
    patientName: z.string().trim().min(1, "Enter the patient name.").max(120, "The patient name must be 120 characters or fewer."),
  })
  .superRefine((value, ctx) => {
    const hasId = Boolean(value.invoiceId);
    const hasNumber = Boolean(value.invoiceNumber?.trim());
    if (hasId !== hasNumber) {
      ctx.addIssue({ code: "custom", path: ["invoiceId"], message: "Enter both invoice ID and invoice number, or leave both blank." });
    }
  });

export const prescriptionAccess = z.object({
  purpose: z.enum(prescriptionAccessPurposes, { message: "Choose a purpose for viewing prescription data." }),
});

export type PrescriptionCapture = z.infer<typeof prescriptionCapture>;
