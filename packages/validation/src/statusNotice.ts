/**
 * Incidents and planned maintenance for the public status page (ADM-16, /platform/security → Status). Mirrors
 * StatusNoticeController's request records, StatusNoticeService's rules and the ck_status_notice_* constraints: same
 * limits, same words. The notice period for maintenance is configuration and is checked by the API.
 */
import { z } from "zod";

export const NOTICE_KINDS = ["INCIDENT", "MAINTENANCE"] as const;
export const NOTICE_IMPACTS = ["NONE", "MINOR", "MAJOR"] as const;

const CLOCK = /^([01]\d|2[0-3]):[0-5]\d$/;
const CLOCK_MESSAGE = "Use 24-hour time like 14:30.";

export const statusNotice = z
  .object({
    kind: z.enum(NOTICE_KINDS, { message: "Choose incident or maintenance." }),
    title: z.string().trim().min(3, "Use 3 to 120 characters.").max(120, "Use 3 to 120 characters."),
    impact: z.enum(NOTICE_IMPACTS, { message: "Choose the impact." }),
    startDate: z.string().min(1, "Enter when it starts."),
    startTime: z.string().min(1, "Enter the time it starts.").regex(CLOCK, CLOCK_MESSAGE),
    endDate: z.string(),
    endTime: z.string(),
    published: z.boolean(),
    /** Said once, when the notice is created; later words go in updates. Empty on edit. */
    message: z.string().trim().max(1000, "Use 3 to 1000 characters."),
    isNew: z.boolean(),
  })
  .superRefine((v, ctx) => {
    if (v.isNew && v.message.length < 3) ctx.addIssue({ code: "custom", path: ["message"], message: "Say what is happening (3 to 1000 characters)." });
    if (v.kind !== "MAINTENANCE") return;
    if (!v.endDate) ctx.addIssue({ code: "custom", path: ["endDate"], message: "Enter when the maintenance ends." });
    else if (!CLOCK.test(v.endTime)) ctx.addIssue({ code: "custom", path: ["endTime"], message: v.endTime ? CLOCK_MESSAGE : "Enter the time it ends." });
    else if (`${v.endDate}T${v.endTime}` <= `${v.startDate}T${v.startTime}`) ctx.addIssue({ code: "custom", path: ["endDate"], message: "It must end after it starts." });
  });
export type StatusNoticeForm = z.input<typeof statusNotice>;
export type StatusNoticeValues = z.infer<typeof statusNotice>;

export const INCIDENT_STATES = ["INVESTIGATING", "IDENTIFIED", "MONITORING", "RESOLVED"] as const;
export const MAINTENANCE_STATES = ["SCHEDULED", "CANCELLED"] as const;

export const statusUpdate = z.object({
  state: z.string().min(1, "Choose a state."),
  message: z.string().trim().min(3, "Use 3 to 1000 characters.").max(1000, "Use 3 to 1000 characters."),
});
export type StatusUpdateValues = z.infer<typeof statusUpdate>;
