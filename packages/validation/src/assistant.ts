import { z } from "zod";

// AI assistant (AIA-01, AIA-08, AIA-10). The same limits as the API's checks and the database.
export const assistantQuestionForm = z.object({ text: z.string().trim().min(1, "Ask a question.").max(1000, "Keep the question to 1000 characters.") });

export const assistantSettingsForm = (planQuota: number) =>
  z.object({
    enabled: z.boolean(),
    accepted: z.boolean(),
    dailyQuota: z.string().trim().refine((v) => v === "" || (/^\d{1,5}$/.test(v) && Number(v) >= 1 && Number(v) <= planQuota), `Choose from 1 to ${planQuota}, or leave empty.`),
  }).refine((v) => !v.enabled || v.accepted, { path: ["accepted"], message: "Read and accept the notice to switch the assistant on." });
