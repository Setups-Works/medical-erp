/**
 * Racks (CAT-07) and stock adjustments (INV-07): mirror RackController and StockAdjustmentController / AdjustmentRules
 * in meno-api. The API has the last word (a taken rack code, a decrease below zero, the reason's direction are answered
 * there). Quantities stay strings (AGENTS.md rule 5); the only checks here are on their text.
 */
import { z } from "zod";

const noControl = /^[^\u0000-\u001f\u007f]*$/;

// ---------------------------------------------------------------- racks

/** 1-20 letters, digits, hyphens or slashes; stored upper-case. Same pattern and message as RackController. */
export const RACK_CODE_PATTERN = /^[A-Za-z0-9/-]{1,20}$/;
export const RACK_CODE_MESSAGE = "Use 1 to 20 letters, digits, hyphens or slashes.";
export const RACK_NAME_MAX = 80;
export const RACK_NOTE_MAX = 200;

export const rackForm = z.object({
  /** Chosen on add; an existing rack's branch cannot change, so the edit form ignores it. */
  branchId: z.string(),
  code: z
    .string()
    .transform((v) => v.trim().toUpperCase())
    .refine((v) => v !== "", "Enter a rack code.")
    .refine((v) => v === "" || RACK_CODE_PATTERN.test(v), RACK_CODE_MESSAGE),
  name: z.string().trim().min(1, "Enter the rack name.").max(RACK_NAME_MAX, `Use up to ${RACK_NAME_MAX} characters.`).regex(noControl, "Remove special characters."),
  note: z.string().trim().max(RACK_NOTE_MAX, `Use up to ${RACK_NOTE_MAX} characters.`).regex(noControl, "Remove special characters."),
  active: z.boolean(),
});
export type RackForm = z.input<typeof rackForm>;
export type RackValues = z.output<typeof rackForm>;

/** The add form also needs a branch; the edit form skips it. */
export const newRackForm = rackForm.refine((v) => v.branchId.trim() !== "", { path: ["branchId"], message: "Choose the branch." });

// ---------------------------------------------------------------- stock adjustments

export const ADJUSTMENT_NOTE_MIN = 3;
export const ADJUSTMENT_NOTE_MAX = 200;
export const ADJUSTMENT_MAX_LINES = 100;
const NOTE_MESSAGE = `Give a note of ${ADJUSTMENT_NOTE_MIN} to ${ADJUSTMENT_NOTE_MAX} characters.`;

/** Signed decimal text, up to 14 whole digits and 4 decimals, like -3 or 12.5 (the API's pattern). */
export const ADJUSTMENT_QTY_PATTERN = /^-?[0-9]{1,14}(\.[0-9]{1,4})?$/;
export const ADJUSTMENT_QTY_MESSAGE = "Use a number with up to 4 decimals, like -3 or 12.5.";

/** True when the text is a quantity but zero (a zero change moves nothing, so the API refuses it). */
export const isZeroQty = (v: string) => ADJUSTMENT_QTY_PATTERN.test(v.trim()) && !/[1-9]/.test(v);

const tidy = (v: string) => v.trim().replace(/\s+/g, " ");

export const adjustmentNote = z
  .string()
  .transform(tidy)
  .refine((v) => v.length >= ADJUSTMENT_NOTE_MIN && v.length <= ADJUSTMENT_NOTE_MAX, NOTE_MESSAGE)
  .refine((v) => noControl.test(v), "Remove special characters.");

export const adjustmentLine = z.object({
  batchId: z.string().min(1, "Choose a batch."),
  qtyChange: z
    .string()
    .trim()
    .refine((v) => ADJUSTMENT_QTY_PATTERN.test(v), ADJUSTMENT_QTY_MESSAGE)
    .refine((v) => !isZeroQty(v), "Enter a change other than zero."),
});

export const adjustmentForm = z
  .object({
    reasonCode: z.string().min(1, "Choose a reason."),
    note: adjustmentNote,
    lines: z.array(adjustmentLine).min(1, "Add at least one batch.").max(ADJUSTMENT_MAX_LINES, `An adjustment can have up to ${ADJUSTMENT_MAX_LINES} lines.`),
  })
  .superRefine((v, ctx) => {
    const seen = new Set<string>();
    v.lines.forEach((l, i) => {
      if (seen.has(l.batchId)) ctx.addIssue({ code: "custom", path: ["lines", i, "batchId"], message: "This batch is already on the list." });
      seen.add(l.batchId);
    });
  });
export type AdjustmentForm = z.input<typeof adjustmentForm>;
export type AdjustmentValues = z.output<typeof adjustmentForm>;

/** Reject needs a reason (3 to 200 characters); approve's note is optional but has the same limits when given. */
export const rejectForm = z.object({ decisionNote: adjustmentNote });
export type RejectForm = z.input<typeof rejectForm>;
export const approveForm = z.object({
  decisionNote: z
    .string()
    .transform(tidy)
    .refine((v) => v === "" || (v.length >= ADJUSTMENT_NOTE_MIN && v.length <= ADJUSTMENT_NOTE_MAX), NOTE_MESSAGE),
});
export type ApproveForm = z.input<typeof approveForm>;
