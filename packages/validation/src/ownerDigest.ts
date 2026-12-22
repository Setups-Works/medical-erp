import { z } from "zod";

// Owner daily digest (NTF-07). The same rules as the API's checks and the database constraints.
export const DIGEST_RECIPIENTS_MAX = 5;
const EMAIL = /^[^@\s,;]{1,64}@[^@\s,;]{1,190}\.[^@\s,;.]{2,}$/;
const MOBILE = /^[6-9][0-9]{9}$/;

/** Splits what was typed into entries (commas, spaces or new lines), no repeats. */
export const splitDigestList = (text: string): string[] => Array.from(new Set(text.split(/[\s,;]+/).map((a) => a.trim()).filter(Boolean)));

export const ownerDigestForm = z
  .object({
    enabled: z.boolean(),
    sendHour: z.string().regex(/^([0-9]|1[0-9]|2[0-3])$/, "Choose an hour from 0 to 23."),
    sections: z.array(z.string()).min(1, "Choose at least one section."),
    viaEmail: z.boolean(),
    emailTo: z.string().trim(),
    viaWhatsapp: z.boolean(),
    whatsappTo: z.string().trim(),
  })
  .superRefine((v, ctx) => {
    const emails = splitDigestList(v.emailTo.toLowerCase());
    const numbers = splitDigestList(v.whatsappTo);
    if (emails.length > DIGEST_RECIPIENTS_MAX) ctx.addIssue({ code: "custom", path: ["emailTo"], message: `Enter at most ${DIGEST_RECIPIENTS_MAX} email addresses.` });
    else if (emails.some((a) => !EMAIL.test(a))) ctx.addIssue({ code: "custom", path: ["emailTo"], message: "Enter valid email addresses." });
    if (numbers.length > DIGEST_RECIPIENTS_MAX) ctx.addIssue({ code: "custom", path: ["whatsappTo"], message: `Enter at most ${DIGEST_RECIPIENTS_MAX} numbers.` });
    else if (numbers.some((n) => !MOBILE.test(n))) ctx.addIssue({ code: "custom", path: ["whatsappTo"], message: "Enter 10-digit mobile numbers starting with 6 to 9." });
    if (v.enabled && !((v.viaEmail && emails.length > 0) || (v.viaWhatsapp && numbers.length > 0))) {
      ctx.addIssue({ code: "custom", path: [v.viaWhatsapp && !v.viaEmail ? "whatsappTo" : "emailTo"], message: "Add at least one address or number to send to, or switch the digest off." });
    }
  });
