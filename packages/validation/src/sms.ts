/** SMS integration (NTF-04): mirrors SmsIntegrationService. The header, entity id and template id formats are the DLT's; the lengths of text come from the API (variableMax, bodyMax). */
import { z } from "zod";

export const SMS_SENDER_PATTERN = /^[A-Za-z]{3,11}$/;
export const SMS_DLT_ID_PATTERN = /^[0-9]{10,25}$/;
export const SMS_MOBILE_PATTERN = /^[6-9][0-9]{9}$/;
export const SMS_PLACEHOLDER = "{#var#}";

export const smsSettingsForm = z.object({
  enabled: z.boolean(),
  senderId: z.string().trim().refine((v) => v === "" || SMS_SENDER_PATTERN.test(v), "The sender header is 3 to 11 letters, as registered on DLT."),
  entityId: z.string().trim().refine((v) => v === "" || SMS_DLT_ID_PATTERN.test(v), "The entity id is 10 to 25 digits, as shown on your DLT portal."),
}).refine((v) => !v.enabled || (v.senderId !== "" && v.entityId !== ""), { message: "Enter the sender header and the entity id before switching SMS on.", path: ["enabled"] });

export const smsTemplateForm = (bodyMax: number) => z.object({
  purpose: z.string().min(1, "Choose what the message is for."),
  category: z.string().min(1, "Choose the DLT category."),
  name: z.string().trim().min(2, "Give it a name of at least 2 characters.").max(60, "Use up to 60 characters."),
  dltTemplateId: z.string().trim().regex(SMS_DLT_ID_PATTERN, "The template id is 10 to 25 digits, as shown on your DLT portal."),
  body: z.string().trim().min(5, "Paste the approved text.").max(bodyMax, `Use up to ${bodyMax} characters.`),
  active: z.boolean(),
});

export const smsTestForm = z.object({ templateId: z.string().min(1, "Choose a template."), to: z.string().trim().regex(SMS_MOBILE_PATTERN, "Enter a 10-digit mobile number.") });

/** How many values a template takes. */
export const smsVariableCount = (body: string) => body.split(SMS_PLACEHOLDER).length - 1;
