import { z } from "zod";

// Accountant (CA) access (PLT-27). The same rules as the API's checks and the database constraints.
export const ACCOUNTANT_NAME_MAX = 100;
export const ACCOUNTANT_NOTE_MAX = 200;
const EMAIL = /^[^@\s,;]{1,64}@[^@\s,;]{1,190}\.[^@\s,;.]{2,}$/;
const DATE = /^\d{4}-\d{2}-\d{2}$/;

export const accountantInviteForm = z.object({
  fullName: z.string().trim().min(1, "Enter the accountant's name.").max(ACCOUNTANT_NAME_MAX, `Use at most ${ACCOUNTANT_NAME_MAX} characters.`),
  email: z.string().trim().max(254, "That email is too long.").regex(EMAIL, "Enter a valid email address."),
  endsOn: z.string().trim().regex(DATE, "Choose the last day of access."),
  note: z.string().trim().max(ACCOUNTANT_NOTE_MAX, `Use at most ${ACCOUNTANT_NOTE_MAX} characters.`),
});

export const accountantExtendForm = z.object({ endsOn: z.string().trim().regex(DATE, "Choose the last day of access.") });
