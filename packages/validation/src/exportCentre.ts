import { z } from "zod";

// Export centre (RPT-11, ADM-07, SEC-11). The same rules as the API's checks (Bean Validation and the service) and the database constraints.
export const EXPORT_NAME_MAX = 80;
export const EXPORT_TEXT_MAX = 100;
export const EXPORT_TEXT_MIN = 2;
export const EXPORT_RECIPIENTS_MAX = 10;
export const EXPORT_EMAIL_MAX = 254;
const EMAIL = /^[^@\s,;]{1,64}@[^@\s,;]{1,190}\.[^@\s,;.]{2,}$/;
const DATE = /^\d{4}-\d{2}-\d{2}$/;

const date = (message: string) => z.string().trim().refine((v) => v === "" || DATE.test(v), message);

export const exportRequestForm = z
  .object({
    format: z.enum(["CSV", "XLSX", "PDF"], { message: "Choose CSV, Excel or PDF." }),
    from: date("Enter a valid date."),
    to: date("Enter a valid date."),
    asOf: date("Enter a valid date."),
    q: z.string().trim().max(EXPORT_TEXT_MAX, `Use at most ${EXPORT_TEXT_MAX} characters.`).refine((v) => v === "" || v.length >= EXPORT_TEXT_MIN, `Type at least ${EXPORT_TEXT_MIN} letters to search.`),
  })
  .refine((v) => !v.from || !v.to || v.from <= v.to, { path: ["from"], message: "The From date must be on or before the To date." });

/** Splits what was typed into addresses (commas, spaces or new lines), lower case, no repeats. */
export const splitRecipients = (text: string): string[] => Array.from(new Set(text.split(/[\s,;]+/).map((a) => a.trim().toLowerCase()).filter(Boolean)));

export const exportScheduleForm = z
  .object({
    name: z.string().trim().min(1, "Enter a name.").max(EXPORT_NAME_MAX, `Use at most ${EXPORT_NAME_MAX} characters.`),
    sourceCode: z.string().min(1, "Choose a report from the list."),
    format: z.enum(["CSV", "XLSX", "PDF"], { message: "Choose CSV, Excel or PDF." }),
    period: z.enum(["DAY", "WEEK", "MONTH_TO_DATE", "PREVIOUS_MONTH"], { message: "Choose a period from the list." }),
    frequency: z.enum(["DAILY", "WEEKLY", "MONTHLY"], { message: "Choose how often from the list." }),
    runDay: z.string().trim(),
    runHour: z.string().trim().regex(/^([0-9]|1[0-9]|2[0-3])$/, "Choose an hour from 0 to 23."),
    q: z.string().trim().max(EXPORT_TEXT_MAX, `Use at most ${EXPORT_TEXT_MAX} characters.`).refine((v) => v === "" || v.length >= EXPORT_TEXT_MIN, `Type at least ${EXPORT_TEXT_MIN} letters to search.`),
    recipients: z.string().trim(),
  })
  .superRefine((v, ctx) => {
    if (v.frequency === "WEEKLY" && !/^[1-7]$/.test(v.runDay)) ctx.addIssue({ code: "custom", path: ["runDay"], message: "Choose a day of the week." });
    if (v.frequency === "MONTHLY" && !/^([1-9]|1[0-9]|2[0-8])$/.test(v.runDay)) ctx.addIssue({ code: "custom", path: ["runDay"], message: "Choose a day from 1 to 28." });
    const list = splitRecipients(v.recipients);
    if (list.length < 1 || list.length > EXPORT_RECIPIENTS_MAX) ctx.addIssue({ code: "custom", path: ["recipients"], message: `Enter 1 to ${EXPORT_RECIPIENTS_MAX} email addresses.` });
    else if (list.some((a) => !EMAIL.test(a) || a.length > EXPORT_EMAIL_MAX)) ctx.addIssue({ code: "custom", path: ["recipients"], message: "Enter valid email addresses." });
  });
