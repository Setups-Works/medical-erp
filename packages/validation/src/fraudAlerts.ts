import { z } from "zod";

// Insider-fraud detection (SEC-05). The same rules as the API's checks and the database constraints.
export const FRAUD_NOTE_MIN = 3;
export const FRAUD_NOTE_MAX = 1000;

export const fraudNoteForm = z.object({ note: z.string().trim().min(FRAUD_NOTE_MIN, `Write at least ${FRAUD_NOTE_MIN} characters: what you found or decided.`).max(FRAUD_NOTE_MAX, `Use at most ${FRAUD_NOTE_MAX} characters.`) });

export const fraudRuleForm = z
  .object({
    enabled: z.boolean(),
    threshold: z.string().trim().regex(/^\d{1,9}(\.\d{1,4})?$/, "Enter a number, up to 4 decimals.").refine((v) => Number(v) > 0 && Number(v) <= 1_000_000_000, "Enter more than 0 and at most 1,000,000,000."),
    windowDays: z.string().trim().regex(/^\d{1,2}$/, "Choose 1 to 90 days.").refine((v) => Number(v) >= 1 && Number(v) <= 90, "Choose 1 to 90 days."),
    openHour: z.string().trim(),
    closeHour: z.string().trim(),
    usesHours: z.boolean(),
  })
  .superRefine((v, ctx) => {
    if (!v.usesHours) return;
    const open = Number(v.openHour);
    const close = Number(v.closeHour);
    if (!/^\d{1,2}$/.test(v.openHour) || !/^\d{1,2}$/.test(v.closeHour) || open < 0 || open > 23 || close < 1 || close > 24 || open >= close) {
      ctx.addIssue({ code: "custom", path: ["openHour"], message: "The opening hour (0 to 23) must be before the closing hour (1 to 24)." });
    }
  });
