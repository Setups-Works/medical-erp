/** Set-up reminders to owners (PLT-28, /platform/onboarding). Mirrors OnboardingNudgeRequest in marunthagam-api: same rules, same words. */
import { z } from "zod";

export const onboardingNudge = z.object({
  template: z.string().min(1, "Choose a message.").max(30, "Choose a message."),
  channel: z.string().refine((v) => v === "EMAIL" || v === "WHATSAPP", "Choose email or WhatsApp."),
});
export type OnboardingNudgeForm = z.input<typeof onboardingNudge>;
export type OnboardingNudgeValues = z.infer<typeof onboardingNudge>;
