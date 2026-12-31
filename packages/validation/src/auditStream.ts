/**
 * Streaming the audit log to a security tool (/admin/audit, ADM-18). Mirrors EndpointRequest in marunthagam-api
 * AuditStreamController: a name of 1-80 characters and a web address of up to 500 characters. Whether the address is
 * https, public and reachable is the API's answer (AUDIT_STREAM_URL_INVALID); the form only catches the obvious.
 */
import { z } from "zod";

// eslint-disable-next-line no-control-regex
const noControl = /^[^\u0000-\u001f\u007f]*$/;

export const auditStreamForm = z.object({
  label: z.string().trim().min(1, "Enter a name for this stream.").max(80, "Use up to 80 characters.").regex(noControl, "Remove special characters."),
  url: z
    .string()
    .trim()
    .min(1, "Enter the address that receives the entries.")
    .max(500, "Use up to 500 characters.")
    .regex(/^https?:\/\/[^\s/?#]+[^\s]*$/i, "Enter a full web address, like https://siem.example.com/hooks/meno."),
});
export type AuditStreamForm = z.infer<typeof auditStreamForm>;
