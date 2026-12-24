import { z } from "zod";

/** A business's WhatsApp Business connection (ADM-01). */
export const whatsappConnectionForm = z.object({
  phoneNumberId: z.string().regex(/^[0-9]{5,40}$/, "Digits only."),
  language: z.string().regex(/^[a-z]{2}(_[A-Z]{2})?$/, "For example en or en_US."),
  accessToken: z.string().trim().min(1, "Enter the access token.").max(600),
  appSecret: z.string().trim().min(1, "Enter the app secret.").max(200),
  verifyToken: z.string().trim().min(8, "At least 8 characters.").max(100),
  enabled: z.boolean(),
});
export type WhatsAppConnectionValues = z.infer<typeof whatsappConnectionForm>;

/** Linking a phone (ADR-0032): the risk is accepted knowingly and a daily limit is set. The server holds its own ceiling. */
export const whatsappLinkForm = z.object({
  acceptRisk: z.boolean().refine((v) => v, "Tick the box to accept the risk."),
  dailyLimit: z.string().trim().regex(/^[1-9][0-9]{0,3}$/, "Enter a whole number of messages, 1 or more.").refine((v) => Number(v) <= 2000, "Enter at most 2000."),
});
export type WhatsAppLinkValues = z.infer<typeof whatsappLinkForm>;
