/**
 * Set-up help (/onboarding/help, AUT-14): mirrors HelpController in marunthagam-api (HelpCallRequestBody, HelpSupportAccessBody,
 * ck_help_call_request_*, ck_support_grant_*). The limits (call windows, how far ahead, hours) are CONFIGURATION that
 * the API sends in `limits`, so the schemas are built from them at runtime; nothing about a particular limit is
 * written here. Only the field lengths (note 300 / 200) are fixed, like the database columns.
 */
import { z } from "zod";
import { INDIAN_MOBILE_PATTERN } from "./fields";

export const HELP_CALL_NOTE_MAX = 300;
export const HELP_ACCESS_NOTE_MAX = 200;
/** What a grant lets the other side do. The API's `SupportScope` / `SupportGrantee` enums; the person always picks. */
export const SUPPORT_SCOPES = ["VIEW", "ASSIST"] as const;
export const SUPPORT_GRANTEES = ["SUPPORT", "PARTNER"] as const;

// eslint-disable-next-line no-control-regex
const CONTROL = /[\u0000-\u001f\u007f]/;

const note = (max: number) =>
  z
    .string()
    .trim()
    .max(max, `Keep it under ${max} characters.`)
    .refine((v) => !CONTROL.test(v), "Remove line breaks and special characters.");

export type CallRequestLimits = {
  /** The window codes the API offers. */
  windowCodes: readonly string[];
  /** Earliest and latest day (yyyy-MM-dd): today and today + the configured days, in the business's time zone. */
  minDate: string;
  maxDate: string;
};

export function callRequestForm(limits: CallRequestLimits) {
  return z.object({
    preferredDate: z
      .string()
      .min(1, "Pick the day you would like the call.")
      .refine((v) => v >= limits.minDate && v <= limits.maxDate, "Pick a day from today to the last day shown."),
    window: z
      .string()
      .min(1, "Choose a time of day.")
      .refine((v) => limits.windowCodes.includes(v), "Choose one of the times shown."),
    phone: z
      .string()
      .transform((v) => v.replace(/[\s-]/g, "").replace(/^(\+91|0)/, ""))
      .refine((v) => INDIAN_MOBILE_PATTERN.test(v), "Enter a 10-digit mobile number starting with 6, 7, 8 or 9."),
    language: z.string(),
    note: note(HELP_CALL_NOTE_MAX),
  });
}
export type CallRequestFormInput = z.input<ReturnType<typeof callRequestForm>>;
export type CallRequestFormValues = z.output<ReturnType<typeof callRequestForm>>;

export type SupportAccessLimits = { minHours: number; maxHours: number };

export function supportAccessForm(limits: SupportAccessLimits) {
  return z.object({
    scope: z.enum(SUPPORT_SCOPES, { message: "Choose what support may do." }),
    grantedToKind: z.enum(SUPPORT_GRANTEES, { message: "Choose who the access is for." }),
    hours: z
      .string()
      .trim()
      .refine((v) => /^\d{1,3}$/.test(v) && Number(v) >= limits.minHours && Number(v) <= limits.maxHours, `Enter whole hours from ${limits.minHours} to ${limits.maxHours}.`)
      .transform((v) => Number(v)),
    note: note(HELP_ACCESS_NOTE_MAX),
  });
}
export type SupportAccessFormInput = z.input<ReturnType<typeof supportAccessForm>>;
export type SupportAccessFormValues = z.output<ReturnType<typeof supportAccessForm>>;
