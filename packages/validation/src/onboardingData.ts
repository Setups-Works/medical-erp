import { z } from "zod";

/** The data step (AUT-10): how the pharmacy brings its data in. The allowed paths come from the API (`onboarding_data_path`). */
export const dataPathForm = z.object({
  path: z.string().min(1, "Choose how to bring in your data."),
});

export type DataPathForm = z.infer<typeof dataPathForm>;
