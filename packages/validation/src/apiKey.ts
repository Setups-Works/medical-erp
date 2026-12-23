import { z } from "zod";

// eslint-disable-next-line no-control-regex
const noControl = /^[^\u0000-\u001f\u007f]*$/;
const address = /^(\d{1,3}(\.\d{1,3}){3}|[0-9a-fA-F]*:[0-9a-fA-F:.]+)(\/\d{1,3})?$/;

/** Addresses typed one per line or with commas. */
export const addressList = (text: string) => text.split(/[\s,]+/).filter(Boolean);

/** An API key (ADM-12). The same limits as the API; the most calls a minute comes from the server's settings. */
export const apiKeyForm = (maxPerMinute: number) =>
  z.object({
    name: z.string().trim().min(1, "Give the key a name.").max(80, "Use up to 80 characters.").regex(noControl, "Remove special characters."),
    scopes: z.array(z.string()).min(1, "Choose at least one thing the key may do."),
    requestsPerMinute: z.string().trim().regex(/^\d{1,6}$/, "Enter a whole number.").refine((v) => Number(v) >= 1 && Number(v) <= maxPerMinute, { message: `Enter between 1 and ${maxPerMinute} calls a minute.` }),
    allowedIps: z.string().refine((v) => addressList(v).length <= 20, { message: "Enter up to 20 addresses." }).refine((v) => addressList(v).every((a) => address.test(a)), { message: "Enter IP addresses like 203.0.113.7 or ranges like 203.0.113.0/24." }),
    expiresOn: z.string(),
  });
export type ApiKeyForm = z.infer<ReturnType<typeof apiKeyForm>>;
