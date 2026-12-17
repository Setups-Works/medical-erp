import { z } from "zod";

/** A retail customer's health notes (PTY-02). Mirrors the API's rules; every field is optional. */
export const customerHealthForm = z.object({
  gender: z.string(),
  birthYear: z
    .string()
    .trim()
    .refine((v) => v === "" || (/^[0-9]{4}$/.test(v) && Number(v) >= 1900 && Number(v) <= new Date().getFullYear()), "Enter a birth year between 1900 and this year."),
  allergies: z.string().trim().max(500, "Keep the allergy note under 500 characters."),
});

export type CustomerHealthFormValues = z.output<typeof customerHealthForm>;
