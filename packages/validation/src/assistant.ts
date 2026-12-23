import { z } from "zod";

// AI assistant (AIA-01, AIA-08, AIA-10). The same limits as the API's checks and the database.
export const assistantQuestionForm = z.object({ text: z.string().trim().min(1, "Ask a question.").max(1000, "Keep the question to 1000 characters.") });

export const assistantSettingsForm = (planQuota: number) =>
  z.object({
    enabled: z.boolean(),
    accepted: z.boolean(),
    dailyQuota: z.string().trim().refine((v) => v === "" || (/^\d{1,5}$/.test(v) && Number(v) >= 1 && Number(v) <= planQuota), `Choose from 1 to ${planQuota}, or leave empty.`),
  }).refine((v) => !v.enabled || v.accepted, { path: ["accepted"], message: "Read and accept the notice to switch the assistant on." });

// AIA-12: store documents. The server reads the kind from the bytes and has the final word on size.
export const assistantDocumentForm = (maxBytes: number) =>
  z.object({
    title: z.string().trim().max(120, "Give a title of 1 to 120 characters."),
    file: z.object({ name: z.string(), size: z.number().positive("Choose a file to upload.").max(maxBytes, "The file is too large.") }, { message: "Choose a file to upload." }),
  });
export const assistantDocumentTitle = z.string().trim().min(1, "Give a title of 1 to 120 characters.").max(120, "Give a title of 1 to 120 characters.");
export const assistantDocumentQuery = z.string().trim().min(3, "Search with 3 to 200 characters.").max(200, "Search with 3 to 200 characters.");
