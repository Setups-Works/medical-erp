import { z } from "zod";

/**
 * One dosage label (INV-21), the particulars of Drugs Rules 1945, Rule 94(2). The words come from the prescription and are
 * typed by the person printing: Marunthagam never suggests a dose. Printed only, never stored.
 */
export const dosageLabelForm = z
  .object({
    patientName: z.string().trim().min(1, "Enter the patient's name.").max(120, "Keep the name to 120 characters."),
    quantity: z.string().trim().min(1, "Enter the quantity.").max(40, "Keep the quantity to 40 characters."),
    dose: z.string().trim().max(80, "Keep the dose to 80 characters."),
    frequency: z.string().trim().max(80, "Keep the frequency to 80 characters."),
    timing: z.string().trim().max(80, "Keep the timing to 80 characters."),
    instructions: z.string().trim().max(200, "Keep the instructions to 200 characters."),
    registerNo: z.string().trim().max(40, "Keep the register number to 40 characters."),
    externalUse: z.boolean(),
  })
  .refine((v) => v.externalUse || v.dose.length > 0, { path: ["dose"], message: "Enter the dose, or mark it for external use." });
export type DosageLabelForm = z.infer<typeof dosageLabelForm>;
