/**
 * Privileged access (SEC-06, /platform/privileged-access). Mirrors PrivilegedAccessController's request records and
 * PrivilegedAccessService's rules, and the ck_privileged_* / ck_break_glass_* constraints: same limits, same words.
 * Minutes and the list of gated actions are configuration read from the API; the limits here are the database's.
 */
import { z } from "zod";

const REASON = z.string().trim().min(10, "Give a reason of 10 to 300 characters.").max(300, "Give a reason of 10 to 300 characters.");
const NOTE_MAX = "Keep the note under 300 characters.";
const noControl = (v: string) => !/[\u0000-\u001f\u007f]/.test(v);

const minutes = z
  .string()
  .trim()
  .refine((v) => v === "" || (/^\d{1,5}$/.test(v) && Number(v) >= 5 && Number(v) <= 10080), "Use 5 to 10080 minutes.");

export const elevationRequest = z.object({
  actionCode: z.string().min(1, "Choose an action."),
  minutes,
  reason: REASON.refine(noControl, "Use plain text."),
});
export type ElevationRequestForm = z.input<typeof elevationRequest>;
export type ElevationRequestValues = z.infer<typeof elevationRequest>;

/** Approving or refusing an elevation. Refusing needs a note; you may grant fewer minutes than asked. */
export const elevationDecision = z
  .object({
    approve: z.boolean(),
    minutes,
    note: z.string().trim().max(300, NOTE_MAX),
  })
  .superRefine((v, ctx) => {
    if (!v.approve && v.note.length === 0) ctx.addIssue({ code: "custom", path: ["note"], message: "Say why you are refusing." });
  });
export type ElevationDecisionForm = z.input<typeof elevationDecision>;
export type ElevationDecisionValues = z.infer<typeof elevationDecision>;

export const approvalRequest = z.object({
  actionCode: z.string().min(1, "Choose an action."),
  subjectId: z.string().min(1, "Choose the business."),
  reason: REASON.refine(noControl, "Use plain text."),
});
export type ApprovalRequestForm = z.input<typeof approvalRequest>;
export type ApprovalRequestValues = z.infer<typeof approvalRequest>;

export const approvalDecision = z
  .object({ approve: z.boolean(), note: z.string().trim().max(300, NOTE_MAX) })
  .superRefine((v, ctx) => {
    if (!v.approve && v.note.length === 0) ctx.addIssue({ code: "custom", path: ["note"], message: "Say why you are refusing." });
  });
export type ApprovalDecisionForm = z.input<typeof approvalDecision>;
export type ApprovalDecisionValues = z.infer<typeof approvalDecision>;

export const BREAK_GLASS_PASSWORD_MIN = 20;

export const breakGlassAccount = z.object({
  email: z.string().trim().min(1, "Enter an email address.").max(254, "Use up to 254 characters.").email("Enter a valid email address."),
  fullName: z.string().trim().min(2, "Use 2 to 120 characters.").max(120, "Use 2 to 120 characters."),
  password: z
    .string()
    .min(BREAK_GLASS_PASSWORD_MIN, `Use ${BREAK_GLASS_PASSWORD_MIN} to 200 characters.`)
    .max(200, `Use ${BREAK_GLASS_PASSWORD_MIN} to 200 characters.`),
});
export type BreakGlassAccountForm = z.input<typeof breakGlassAccount>;
export type BreakGlassAccountValues = z.infer<typeof breakGlassAccount>;

/** The emergency door on the sign-in page: the sealed account, with a reason that is kept and reviewed. */
export const breakGlassLogin = z.object({
  email: z.string().trim().min(1, "Enter the account's email.").email("Enter a valid email address."),
  password: z.string().min(1, "Enter the password.").max(200, "Keep it under 200 characters."),
  reason: REASON.refine(noControl, "Use plain text."),
});
export type BreakGlassLoginForm = z.input<typeof breakGlassLogin>;
export type BreakGlassLoginValues = z.infer<typeof breakGlassLogin>;

export const breakGlassReview = z.object({
  note: z.string().trim().min(10, "Write 10 to 300 characters.").max(300, "Write 10 to 300 characters."),
});
export type BreakGlassReviewForm = z.input<typeof breakGlassReview>;
export type BreakGlassReviewValues = z.infer<typeof breakGlassReview>;

export const securityKeyLabel = z.object({
  label: z.string().trim().min(1, "Name the key.").max(60, "Use up to 60 characters."),
});
export type SecurityKeyLabelForm = z.input<typeof securityKeyLabel>;
export type SecurityKeyLabelValues = z.infer<typeof securityKeyLabel>;

export const privilegedSettingEdit = z.object({
  value: z.coerce.number({ message: "Enter a number." }).int("Use a whole number.").min(0, "Use a number from 0 to 100000.").max(100000, "Use a number from 0 to 100000."),
});
export type PrivilegedSettingEditForm = z.input<typeof privilegedSettingEdit>;
export type PrivilegedSettingEdit = z.infer<typeof privilegedSettingEdit>;

export const privilegedActionEdit = z.object({ elevationRequired: z.boolean(), twoPerson: z.boolean() });
export type PrivilegedActionEdit = z.infer<typeof privilegedActionEdit>;
