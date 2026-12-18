import { z } from "zod";

/** A retail customer's patient profile (PTY-02, PTY-30). Mirrors the API's rules; every field is optional, but nothing is kept without consent. */
const today = () => new Date().toISOString().slice(0, 10);

export const customerHealthForm = z
  .object({
    gender: z.string(),
    birthYear: z
      .string()
      .trim()
      .refine((v) => v === "" || (/^[0-9]{4}$/.test(v) && Number(v) >= 1900 && Number(v) <= new Date().getFullYear()), "Enter a birth year between 1900 and this year."),
    birthDate: z.string().trim().refine((v) => v === "" || (/^\d{4}-\d{2}-\d{2}$/.test(v) && v >= "1900-01-01" && v <= today()), "Enter a date of birth between 1900 and today."),
    allergies: z.string().trim().max(500, "Keep the allergy note under 500 characters."),
    chronicConditions: z.string().trim().max(500, "Keep the long-term conditions under 500 characters."),
    regularDoctor: z.string().trim().max(120, "Keep the doctor's name under 120 characters."),
    // 14 digits; spaces or hyphens between groups are fine (the API keeps the digits).
    abhaNumber: z.string().trim().refine((v) => v === "" || /^\d{14}$/.test(v.replace(/[\s-]/g, "")), "An ABHA number has 14 digits."),
    consent: z.boolean(),
  })
  .refine((v) => v.birthDate === "" || v.birthYear === "" || v.birthDate.slice(0, 4) === v.birthYear, { path: ["birthYear"], message: "The birth year doesn't match the date of birth." });

export type CustomerHealthFormValues = z.output<typeof customerHealthForm>;

/** Interest on overdue (PTY-29): a rate and a basis, both or neither. */
export const partyInterestForm = z
  .object({
    ratePct: z.string().trim().refine((v) => v === "" || (/^\d{1,3}(\.\d{1,4})?$/.test(v) && Number(v) > 0 && Number(v) <= 100), "Enter a rate above 0 and up to 100."),
    basis: z.string(),
  })
  .refine((v) => (v.ratePct === "") === (v.basis === "" ), { path: ["basis"], message: "Enter both the rate and the basis, or neither." });

export type PartyInterestFormValues = z.output<typeof partyInterestForm>;
