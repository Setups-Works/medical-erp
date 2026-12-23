import { z } from "zod";

/** A staff follow-up (CRM-06). */
export const followUpForm = z.object({ title: z.string().trim().min(1, "Say what to do.").max(200), dueDate: z.string().min(1, "Choose a date."), assignee: z.string().trim().max(100) });
export type FollowUpValues = z.infer<typeof followUpForm>;
