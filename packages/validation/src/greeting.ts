import { z } from "zod";

const template = z.string().regex(/^$|^[a-z0-9_]{1,80}$/, "Use the template name: small letters, numbers and _.");

/** Greeting settings and festivals (CRM-12). */
export const greetingSettingsForm = z.object({ birthdayTemplate: template, anniversaryTemplate: template, automatic: z.boolean() });
export type GreetingSettingsValues = z.infer<typeof greetingSettingsForm>;

export const festivalForm = z.object({
  name: z.string().trim().min(1, "Enter a name.").max(100),
  date: z.string().min(1, "Choose a date."),
  template: z.string().regex(/^[a-z0-9_]{1,80}$/, "Enter the approved template name."),
});
export type FestivalValues = z.infer<typeof festivalForm>;
