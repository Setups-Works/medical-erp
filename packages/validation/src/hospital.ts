import { z } from "zod";

// Hospital pharmacy and GST provider forms (INT-01, INT-09, INT-13, INT-14). The same rules as the API and the database.
const words = (max: number, message: string) => z.string().trim().min(1, message).max(max);
const percent = z.string().trim().regex(/^(100(\.0{1,2})?|\d{1,2}(\.\d{1,2})?)$/, "Enter 0 to 100.");

export const hospitalPayerForm = z.object({ name: words(120, "Enter the payer's name."), type: words(30, "Choose a kind of payer."), copayPct: percent, active: z.boolean() });

export const admissionForm = z.object({
  branchId: z.string().min(1, "Choose a branch."),
  ipNo: z.string().trim().max(40).regex(/^[A-Za-z0-9][A-Za-z0-9/._-]*$/, "Enter the IP number: letters, digits and / . _ -"),
  name: words(120, "Enter the patient's name."),
  age: z.string().trim().regex(/^$|^(\d{1,2}|1[0-2]\d|130)$/, "Enter an age from 0 to 130."),
  mobile: z.string().trim().regex(/^$|^\+?[0-9 -]{8,18}$/, "Enter a phone number."),
  ward: words(60, "Enter the ward."),
  bed: z.string().trim().max(20),
  doctorName: z.string().trim().max(120),
  payerId: z.string(),
  payerRef: z.string().trim().max(60),
});

export const indentForm = z.object({
  refNo: words(40, "Enter the indent number."),
  lines: z.array(z.object({ itemName: words(200, "Name the medicine."), qty: z.string().trim().regex(/^(?!0+(\.0+)?$)\d{1,8}(\.\d{1,3})?$/, "Enter a quantity above 0.") })).min(1, "Add at least one medicine.").max(100),
});

const address = z.string().trim().max(500).regex(/^https:\/\/[^\s]+$/, "Give a public https address.");
export const gspForm = z.object({
  einvoiceUrl: address,
  ewayUrl: z.union([z.literal(""), address]),
  authHeader: z.string().trim().max(60).regex(/^[A-Za-z][A-Za-z0-9-]*$/, "Use letters, digits and -."),
  key: z.string().max(2000),
});

/** Field name to first message, for a form that shows errors beside its fields. */
export function formErrors(result: { success: boolean; error?: { issues: { path: PropertyKey[]; message: string }[] } }): Record<string, string> {
  const found: Record<string, string> = {};
  for (const i of result.error?.issues ?? []) found[i.path.join(".")] ??= i.message;
  return found;
}
