import { z } from "zod";

// Dose reminders (NTF-06). The same limits as the API's checks and the database.
export const parseDoseTimes = (raw: string) => raw.split(/[,\s]+/).map((t) => t.trim()).filter(Boolean);

export const dosePlanForm = z
  .object({
    partyId: z.string().min(1, "Choose one of your customers."),
    medicine: z.string().trim().min(1, "Enter the medicine's name.").max(120, "Keep the name to 120 characters."),
    times: z.string().refine((v) => {
      const t = parseDoseTimes(v);
      return t.length >= 1 && t.length <= 6 && t.every((x) => /^([01]\d|2[0-3]):[0-5]\d$/.test(x));
    }, "Give 1 to 6 times of day, like 08:00, 20:00."),
    startDate: z.string(),
    endDate: z.string().min(1, "Choose the last day."),
    consent: z.boolean(),
  })
  .refine((v) => !v.startDate || !v.endDate || v.endDate >= v.startDate, { path: ["endDate"], message: "The last day must be on or after the first." });
