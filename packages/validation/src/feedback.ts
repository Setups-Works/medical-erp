import { z } from "zod";

// Customer feedback (ENG-02). The same limits as the API's checks and the database.
export const feedbackSettingsForm = z
  .object({
    enabled: z.boolean(),
    template: z.string().trim().regex(/^[a-z0-9_]{0,80}$/, "Use small letters, numbers and _."),
    linkDays: z.string().trim().regex(/^\d{1,3}$/, "The link can stay open for 1 to 365 days.").refine((v) => Number(v) >= 1 && Number(v) <= 365, "The link can stay open for 1 to 365 days."),
    question: z.string().trim().min(1, "Write a question.").max(200, "Keep the question to 200 characters."),
  })
  .refine((v) => !v.enabled || v.template !== "", { path: ["template"], message: "Name the approved template that carries the feedback link." });

export const feedbackAnswerForm = z.object({
  rating: z.number({ message: "Choose a rating." }).int().min(1, "Choose a rating.").max(5),
  comment: z.string().trim().max(1000, "Keep the comment to 1000 characters."),
});

export const feedbackFollowUpForm = z.object({ staffNote: z.string().trim().max(300, "Keep the note to 300 characters.") });
