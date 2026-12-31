/** Set-up reminders to owners (PLT-28, /platform/onboarding). Mirrors OnboardingNudgeRequest in marunthagam-api: same rules, same words. */
import { z } from "zod";

export const onboardingNudge = z.object({
  template: z.string().min(1, "Choose a message.").max(30, "Choose a message."),
  channel: z.string().refine((v) => v === "EMAIL" || v === "WHATSAPP", "Choose email or WhatsApp."),
});
export type OnboardingNudgeForm = z.input<typeof onboardingNudge>;
export type OnboardingNudgeValues = z.infer<typeof onboardingNudge>;

/** Arrange a set-up call. The day and time are India time; the API checks that they are ahead. */
export const helpCallSchedule = z.object({
  helperId: z.string().min(1, "Choose a helper."),
  date: z.string().min(1, "Pick a day."),
  time: z.string().regex(/^([01]\d|2[0-3]):[0-5]\d$/, "Pick a time."),
});
export type HelpCallScheduleValues = z.infer<typeof helpCallSchedule>;

export const helpCallOutcome = z.object({ outcome: z.string().trim().min(1, "Say what happened.").max(300, "Keep it to 300 characters.") });
export type HelpCallOutcomeValues = z.infer<typeof helpCallOutcome>;
