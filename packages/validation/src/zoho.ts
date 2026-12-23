import { z } from "zod";

/** Zoho Books connection (INT-15). */
export const zohoForm = z.object({
  organisationId: z.string().regex(/^[0-9]{1,40}$/, "Digits only."),
  clientId: z.string().trim().min(1, "Enter the client ID.").max(120),
  clientSecret: z.string().trim().min(1, "Enter the client secret.").max(200),
  refreshToken: z.string().trim().min(1, "Enter the refresh token.").max(200),
  enabled: z.boolean(),
});
export type ZohoValues = z.infer<typeof zohoForm>;
