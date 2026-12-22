import { z } from "zod";

// Head-office control (PLT-29). The same limits as the API's checks and the database.
export const centralPushForm = z.object({
  note: z.string().trim().max(200, "Keep the note to 200 characters."),
});

export const outletOverrideForm = z.object({
  branchId: z.string().min(1, "Choose an outlet."),
  entity: z.string().min(1, "Choose what to change."),
  entityId: z.string().min(1, "Choose the record."),
  field: z.string().min(1, "Choose the field."),
  value: z.string().trim().min(1, "Enter a value.").max(200, "Keep the value to 200 characters."),
});
