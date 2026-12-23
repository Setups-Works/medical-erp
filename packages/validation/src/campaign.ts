import { z } from "zod";

export const templateName = z.string().regex(/^[a-z0-9_]{1,80}$/, "Use the template name: small letters, numbers and _.");

/** A WhatsApp broadcast (ENG-01). */
export const campaignForm = z.object({ name: z.string().trim().min(1, "Enter a name.").max(100), template: templateName, segmentId: z.string() });
export type CampaignValues = z.infer<typeof campaignForm>;
