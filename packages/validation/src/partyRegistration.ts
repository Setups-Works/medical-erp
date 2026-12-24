/**
 * Party registration links (PTY-33): mirrors PartyRegistrationService in marunthagam-api (who the link is for, email, note, reject
 * reason). The API checks every rule again. The party's own form is the Add customer form (`partyForm`).
 */
import { z } from "zod";

export const REGISTRATION_NOTE_MAX = 300;
export const REGISTRATION_REASON_MIN = 3;
export const REGISTRATION_REASON_MAX = 200;
const EMAIL = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;
const noControl = (v: string) => !/\p{Cc}/u.test(v);

/** Make a link: who it is for, an optional email to send it to, an optional fixed customer type and a note for staff. */
export const registrationLinkForm = z.object({
  recipientName: z.string().trim().min(1, "Enter who the link is for.").max(200, "Keep the name under 200 characters.").refine(noControl, "The name can't contain line breaks."),
  recipientEmail: z
    .string()
    .trim()
    .max(254, "Keep the email under 254 characters.")
    .refine((v) => v === "" || EMAIL.test(v), "Enter a valid email address.")
    .optional(),
  kind: z.string().optional(),
  note: z.string().trim().max(REGISTRATION_NOTE_MAX, `Keep the note under ${REGISTRATION_NOTE_MAX} characters.`).refine(noControl, "The note can't contain line breaks.").optional(),
});
export type RegistrationLinkForm = z.input<typeof registrationLinkForm>;

export const registrationReasonForm = z.object({
  reason: z
    .string()
    .trim()
    .min(REGISTRATION_REASON_MIN, `Give a reason of ${REGISTRATION_REASON_MIN} to ${REGISTRATION_REASON_MAX} characters.`)
    .max(REGISTRATION_REASON_MAX, `Give a reason of ${REGISTRATION_REASON_MIN} to ${REGISTRATION_REASON_MAX} characters.`)
    .refine(noControl, "A reason can't contain line breaks."),
});
