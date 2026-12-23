import { z } from "zod";

// Customer support tickets (CRM-07). The same limits as the API's checks and the database.
export const customerTicketForm = z.object({
  contact: z.string().trim().min(1, "Say who has the issue: a customer or a name.").max(120, "Keep it to 120 characters."),
  subject: z.string().trim().min(1, "Give the issue a short subject.").max(150, "Keep it to 150 characters."),
  description: z.string().trim().min(1, "Describe the issue.").max(2000, "Keep it to 2000 characters."),
  category: z.string().min(1, "Choose a category."),
  priority: z.string().min(1, "Choose a priority."),
});

export const customerTicketChangeForm = customerTicketForm
  .omit({ contact: true })
  .extend({ status: z.string().min(1), resolution: z.string().trim().max(1000, "Keep the resolution to 1000 characters.") })
  .refine((v) => !["RESOLVED", "CLOSED"].includes(v.status) || v.resolution !== "", { path: ["resolution"], message: "Write how it was resolved." });

export const customerTicketNoteForm = z.object({ body: z.string().trim().min(1, "Write the note.").max(1000, "Keep it to 1000 characters.") });
