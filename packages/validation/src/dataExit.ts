import { z } from "zod";

// Leaving Marunthagam (PLT-37). The same limits as the API's checks and the database.
export const dataExitRequestForm = z.object({
  reason: z.string().trim().max(500, "Keep the reason to 500 characters."),
});

export const dataExitConfirmForm = z.object({
  confirm: z.string().trim().min(1, "Type the business name to confirm.").max(200, "That is too long."),
});
