/**
 * Email notification settings (NTF-02). Mirrors EmailSettingService in marunthagam-api and the `email_setting` table:
 * the sender name goes into the From header (2 to 60 characters, none of < > " @ , ; : or control characters), the
 * reply-to and test addresses are plain addresses of at most 254 characters, trimmed and lower-cased. Blank sender
 * name / reply-to mean "none". Same messages as the API.
 */
import { z } from "zod";

export const EMAIL_SENDER_NAME_MIN = 2;
export const EMAIL_SENDER_NAME_MAX = 60;
export const EMAIL_ADDRESS_MAX = 254;

const EMAIL = /^[a-z0-9._%+-]+@[a-z0-9-]+(\.[a-z0-9-]+)+$/;
// eslint-disable-next-line no-control-regex
const SENDER_NAME = /^[^<>"@,;:\u0000-\u001f\u007f]+$/;

export const EMAIL_SENDER_NAME_MESSAGE = `Enter a name of ${EMAIL_SENDER_NAME_MIN} to ${EMAIL_SENDER_NAME_MAX} letters or numbers, without < > " @ , ; :`;
export const EMAIL_ADDRESS_MESSAGE = "Enter a valid email address.";

/** The sender name as typed; blank becomes null. */
export const emailSenderName = z
  .string()
  .trim()
  .transform((v) => (v === "" ? null : v))
  .refine((v) => v === null || (v.length >= EMAIL_SENDER_NAME_MIN && v.length <= EMAIL_SENDER_NAME_MAX && SENDER_NAME.test(v)), EMAIL_SENDER_NAME_MESSAGE);

/** The reply-to address as typed; blank becomes null. */
export const emailReplyTo = z
  .string()
  .trim()
  .toLowerCase()
  .transform((v) => (v === "" ? null : v))
  .refine((v) => v === null || (v.length <= EMAIL_ADDRESS_MAX && EMAIL.test(v)), EMAIL_ADDRESS_MESSAGE);

/** The address a test email goes to: required. */
export const emailTestAddress = z
  .string()
  .trim()
  .toLowerCase()
  .min(1, "Enter an email address.")
  .refine((v) => v.length <= EMAIL_ADDRESS_MAX && EMAIL.test(v), EMAIL_ADDRESS_MESSAGE);
