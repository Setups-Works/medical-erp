import type { CustomerHealthRequest } from "@marunthagam/api-client";

/** POS-31: health notes taken with a new customer; kept only when the customer agrees. */
export type PatientNotes = { age: string; gender: string; doctor: string; allergies: string; consent: boolean };
export const NO_NOTES: PatientNotes = { age: "", gender: "", doctor: "", allergies: "", consent: false };

const OLDEST = 120;
export const anyNotes = (n: PatientNotes) => Boolean(n.age.trim() || n.gender || n.doctor.trim() || n.allergies.trim());

export function notesProblem(n: PatientNotes): string | null {
  if (!anyNotes(n)) return null;
  if (n.age.trim() && !(/^\d{1,3}$/.test(n.age.trim()) && Number(n.age) <= OLDEST)) return `Enter an age from 0 to ${OLDEST}.`;
  return n.consent ? null : "Ask the customer to agree before these details are kept, or clear them.";
}

/** The profile keeps a birth year, which stays right as years pass; an age would not. */
export const notesBody = (n: PatientNotes, year = new Date().getFullYear()): CustomerHealthRequest => ({
  birthYear: n.age.trim() ? year - Number(n.age) : undefined,
  gender: n.gender || undefined,
  regularDoctor: n.doctor.trim() || undefined,
  allergies: n.allergies.trim() || undefined,
  consent: n.consent,
});
