import { z } from "zod";

// eslint-disable-next-line no-control-regex
const noControl = /^[^\u0000-\u001f\u007f]*$/;

/** A webhook (ADM-12). The API decides whether the address is https, public and allowed (DEVELOPER_WEBHOOK_URL_INVALID). */
export const webhookForm = z.object({
  name: z.string().trim().min(1, "Give the webhook a name.").max(80, "Use up to 80 characters.").regex(noControl, "Remove special characters."),
  url: z.string().trim().min(1, "Enter the address that receives the messages.").max(500, "Use up to 500 characters.").regex(/^https?:\/\/[^\s/?#]+[^\s]*$/i, "Enter a full web address, like https://tools.example.com/hooks/meno."),
  events: z.array(z.string()).min(1, "Choose at least one thing to send."),
  enabled: z.boolean(),
});
export type WebhookForm = z.infer<typeof webhookForm>;
