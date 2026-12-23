import { z } from "zod";

// Tenant security policies (PLT-35). The same rules as the API's checks and the database constraints.
export const securityPolicyForm = z.object({
  minPasswordLength: z.string().trim().regex(/^\d{1,3}$/, "Choose a minimum length from 8 to 128.").refine((v) => Number(v) >= 8 && Number(v) <= 128, "Choose a minimum length from 8 to 128."),
  idleMinutes: z.string().trim().regex(/^\d{1,4}$/, "Choose 0 (no limit) or 5 to 1440 minutes.").refine((v) => Number(v) === 0 || (Number(v) >= 5 && Number(v) <= 1440), "Choose 0 (no limit) or 5 to 1440 minutes."),
  sessionMaxHours: z.string().trim().regex(/^\d{1,3}$/, "Choose 0 (no limit) or 1 to 720 hours.").refine((v) => Number(v) === 0 || (Number(v) >= 1 && Number(v) <= 720), "Choose 0 (no limit) or 1 to 720 hours."),
  mfaGraceDays: z.string().trim().regex(/^\d{1,2}$/, "Choose 0 to 30 days.").refine((v) => Number(v) >= 0 && Number(v) <= 30, "Choose 0 to 30 days."),
});
