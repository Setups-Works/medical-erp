/**
 * Pharmacist master (/compliance/pharmacists, CMP-04). Mirrors PharmacistController.PharmacistRequest, PharmacistRules and
 * the `pharmacist` table in marunthagam-api, with the same words: name, registration number and state council are required; the
 * rest is optional. That the registration is free, the branch is the tenant's and the valid-until date is in the allowed
 * range (configuration) are the API's answers.
 */
import { z } from "zod";
import { INDIAN_MOBILE_PATTERN } from "./fields";

export const PHARMACIST_MESSAGES = {
  name: "Enter the pharmacist's name.",
  regNo: "Enter the registration number.",
  councilState: "Choose the state council.",
  control: "Remove line breaks and other control characters.",
  phone: "Enter a 10-digit mobile number starting with 6, 7, 8 or 9.",
  validUntil: "Enter a valid date.",
} as const;

const DATE_PATTERN = /^\d{4}-\d{2}-\d{2}$/;
// eslint-disable-next-line no-control-regex
const noControlChars = /^[^\u0000-\u001f\u007f-\u009f]*$/;

/** Trimmed, runs of spaces collapsed (as PharmacistRules.tidy). */
const text = (max: number, tooLong: string) =>
  z
    .string()
    .transform((v) => v.trim().replace(/[ ]+/g, " "))
    .pipe(z.string().max(max, tooLong).regex(noControlChars, PHARMACIST_MESSAGES.control));

/** A real calendar day written yyyy-MM-dd (not 2026-02-31). */
const isRealDate = (v: string) => {
  if (!DATE_PATTERN.test(v)) return false;
  const d = new Date(`${v}T00:00:00Z`);
  return !Number.isNaN(d.getTime()) && d.toISOString().slice(0, 10) === v;
};

export const pharmacistForm = z.object({
  name: text(100, "Keep the name under 100 characters.").refine((v) => v !== "", PHARMACIST_MESSAGES.name),
  regNo: text(40, "Keep the registration number under 40 characters.").refine((v) => v !== "", PHARMACIST_MESSAGES.regNo),
  councilState: z.string().min(1, PHARMACIST_MESSAGES.councilState),
  qualification: text(40, "Keep the qualification under 40 characters."),
  phone: z
    .string()
    .transform((v) => v.trim())
    .refine((v) => v === "" || INDIAN_MOBILE_PATTERN.test(v), PHARMACIST_MESSAGES.phone),
  branchId: z.string(),
  userId: z.string(),
  validUntil: z
    .string()
    .transform((v) => v.trim())
    .refine((v) => v === "" || isRealDate(v), PHARMACIST_MESSAGES.validUntil),
  notes: text(200, "Keep the notes under 200 characters."),
  active: z.boolean(),
});
export type PharmacistForm = z.input<typeof pharmacistForm>;
export type PharmacistValues = z.output<typeof pharmacistForm>;
