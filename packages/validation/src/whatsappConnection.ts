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
