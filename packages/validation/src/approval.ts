/**
 * Approval workflows (PLT-19): mirrors ApprovalService in marunthagam-api (the value above which an approval is needed, the reason for
 * a rejection). The API checks every rule again. The threshold stays a string (AGENTS.md rule 5): 0 or more, below 10,000,000,000,
 * up to 2 decimals.
 */
import { z } from "zod";

export const APPROVAL_THRESHOLD_PATTERN = /^(0|[1-9][0-9]{0,9})(\.[0-9]{1,2})?$/;
export const APPROVAL_THRESHOLD_MESSAGE = "Enter an amount of 0 or more, with up to 2 decimals.";
export const APPROVAL_NOTE_MIN = 3;
export const APPROVAL_NOTE_MAX = 200;
const noControl = (v: string) => !/\p{Cc}/u.test(v);

export const approvalRuleForm = z.object({
  enabled: z.boolean(),
  threshold: z.string().trim().refine((v) => APPROVAL_THRESHOLD_PATTERN.test(v), APPROVAL_THRESHOLD_MESSAGE),
  allowSelfApproval: z.boolean(),
});
export type ApprovalRuleForm = z.input<typeof approvalRuleForm>;

/** A rejection needs a reason; an approval or a withdrawal may add a note, but if one is given it is held to the same length. */
export const approvalRejectForm = z.object({
  note: z.string().trim().min(APPROVAL_NOTE_MIN, `Give a reason of ${APPROVAL_NOTE_MIN} to ${APPROVAL_NOTE_MAX} characters.`).max(APPROVAL_NOTE_MAX, `Give a reason of ${APPROVAL_NOTE_MIN} to ${APPROVAL_NOTE_MAX} characters.`).refine(noControl, "A reason can't contain line breaks."),
});
export const approvalNoteForm = z.object({
  note: z.string().trim().max(APPROVAL_NOTE_MAX, `A note is up to ${APPROVAL_NOTE_MAX} characters.`).refine(noControl, "A note can't contain line breaks.").refine((v) => v === "" || v.length >= APPROVAL_NOTE_MIN, `A note is ${APPROVAL_NOTE_MIN} to ${APPROVAL_NOTE_MAX} characters.`),
});
