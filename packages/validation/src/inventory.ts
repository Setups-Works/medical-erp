/**
 * Racks (CAT-07) and stock adjustments (INV-07): mirror RackController and StockAdjustmentController / AdjustmentRules
 * in marunthagam-api. The API has the last word (a taken rack code, a decrease below zero, the reason's direction are answered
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

// ---------------------------------------------------------------- reorder levels (INV-06)

/** Same pattern and message as ReorderLevelController / ReorderRules: a plain non-negative number, up to 4 decimals. */
export const REORDER_QTY_PATTERN = /^[0-9]{1,14}(\.[0-9]{1,4})?$/;
export const REORDER_QTY_MESSAGE = "Use a number with up to 4 decimals, like 10 or 2.5.";
export const REORDER_MAX_BELOW_MIN_MESSAGE = "The maximum can't be lower than the minimum.";
export const REORDER_QTY_POSITIVE_MESSAGE = "The reorder quantity must be more than zero.";

/** Whole units of 1/10 000 for an already pattern-checked quantity: exact (bigint), never a JS float. */
const units = (v: string): bigint => {
  const [whole = "0", frac = ""] = v.trim().split(".");
  return BigInt(whole + frac.padEnd(4, "0"));
};

const qtyText = z.string().trim().refine((v) => REORDER_QTY_PATTERN.test(v), REORDER_QTY_MESSAGE);
/** An optional quantity: an empty box means "not set". */
const optionalQty = z.string().trim().refine((v) => v === "" || REORDER_QTY_PATTERN.test(v), REORDER_QTY_MESSAGE);

export const reorderLevelForm = z
  .object({
    itemId: z.string().min(1, "Choose the medicine."),
    branchId: z.string().min(1, "Choose the branch."),
    minQty: qtyText,
    maxQty: optionalQty,
    reorderQty: optionalQty,
  })
  .superRefine((v, ctx) => {
    if (REORDER_QTY_PATTERN.test(v.minQty) && v.maxQty !== "" && REORDER_QTY_PATTERN.test(v.maxQty) && units(v.maxQty) < units(v.minQty)) {
      ctx.addIssue({ code: "custom", path: ["maxQty"], message: REORDER_MAX_BELOW_MIN_MESSAGE });
    }
    if (v.reorderQty !== "" && REORDER_QTY_PATTERN.test(v.reorderQty) && units(v.reorderQty) === 0n) {
      ctx.addIssue({ code: "custom", path: ["reorderQty"], message: REORDER_QTY_POSITIVE_MESSAGE });
    }
  });
export type ReorderLevelForm = z.input<typeof reorderLevelForm>;
export type ReorderLevelValues = z.output<typeof reorderLevelForm>;

// ---------------------------------------------------------------- stock valuation filter (INV-10)

export const VALUATION_DATE_MESSAGE = "Pick today or an earlier date: stock can't be valued in the future.";
const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

/** The "as on" date of the valuation: a yyyy-MM-dd day that is not after `today` (the business day, passed in so tests are exact). */
export const valuationFilter = (today: string) =>
  z.object({
    asOn: z
      .string()
      .trim()
      .refine((v) => ISO_DATE.test(v), "Pick a date.")
      .refine((v) => !ISO_DATE.test(v) || v <= today, VALUATION_DATE_MESSAGE),
  });

// ---------------------------------------------------------------- stock movement filter (INV-02 / RPT-04)

/** The API's own words for a period the wrong way round (INVENTORY_DATE_RANGE_INVALID). */
export const MOVEMENT_RANGE_MESSAGE = "The 'from' date must not be after the 'to' date.";
export const MOVEMENT_FUTURE_MESSAGE = "Pick today or an earlier date.";
export const MOVEMENT_DATE_MESSAGE = "Pick a date.";
export const MOVEMENT_SEARCH_MESSAGE = "Type at least 2 letters to search.";

/** A blank date means "let the server choose its default period"; a typed one must be a real yyyy-MM-dd day. */
const movementDay = (today: string) =>
  z
    .string()
    .trim()
    .refine((v) => v === "" || ISO_DATE.test(v), MOVEMENT_DATE_MESSAGE)
    .refine((v) => !ISO_DATE.test(v) || v <= today, MOVEMENT_FUTURE_MESSAGE);

/**
 * The stock movement filter: dates are blank or a day that is not after `today` (the business day, passed in so tests are
 * exact), `from` may not be after `to`, and a search is blank or 2+ characters. The longest period is a server setting,
 * so it is not repeated here: the API's INVENTORY_DATE_RANGE_INVALID message (it names the limit) is shown instead.
 */
export const movementFilter = (today: string) =>
  z
    .object({
      from: movementDay(today),
      to: movementDay(today),
      q: z.string().trim().refine((v) => v === "" || v.length >= 2, MOVEMENT_SEARCH_MESSAGE),
    })
    .superRefine((v, ctx) => {
      if (ISO_DATE.test(v.from) && ISO_DATE.test(v.to) && v.from > v.to) {
        ctx.addIssue({ code: "custom", path: ["from"], message: MOVEMENT_RANGE_MESSAGE });
      }
    });
export type MovementFilterValues = z.input<ReturnType<typeof movementFilter>>;

// ---------------------------------------------------------------- block / recall / release a batch (INV-20)

/** Mirrors BatchStatusRules and ck_batch_block_reason. */
export const BATCH_REASON_MIN = 3;
export const BATCH_REASON_MAX = 200;

export const batchStatusSchema = z.object({
  status: z.enum(["ACTIVE", "BLOCKED", "RECALLED"]),
  reason: z
    .string()
    .transform((v) => v.trim().replace(/\s+/g, " "))
    .pipe(
      z
        .string()
        .min(BATCH_REASON_MIN, `Give a reason of at least ${BATCH_REASON_MIN} characters.`)
        .max(BATCH_REASON_MAX, `Keep the reason within ${BATCH_REASON_MAX} characters.`),
    ),
});

// ---------------------------------------------------------------- MRP revision (INV-19)

/** Same pattern as MrpRevisionController: up to 9 digits and 2 decimals. */
const PRICE_PATTERN = /^[0-9]{1,9}(\.[0-9]{1,2})?$/;
const PRICE_MESSAGE = "Enter a price with up to 2 decimals, like 42.50.";

/** Mirrors MrpRevisionService: the PTR can't be more than the MRP; the date is today or within a year (the API checks the end). */
export const mrpRevisionForm = (today: string) =>
  z
    .object({
      mrp: z.string().trim().refine((v) => PRICE_PATTERN.test(v), PRICE_MESSAGE).refine((v) => !PRICE_PATTERN.test(v) || units(v) > 0n, "The MRP must be more than zero."),
      ptr: z.string().trim().refine((v) => v === "" || PRICE_PATTERN.test(v), PRICE_MESSAGE),
      effectiveFrom: z.string().refine((v) => v >= today, "Choose today or a later day."),
      reason: z.string().transform(tidy).pipe(z.string().min(3, "Give a reason of at least 3 characters.").max(200, "Keep the reason within 200 characters.")),
    })
    .superRefine((v, ctx) => {
      if (PRICE_PATTERN.test(v.mrp) && PRICE_PATTERN.test(v.ptr) && units(v.ptr) > units(v.mrp)) {
        ctx.addIssue({ code: "custom", path: ["ptr"], message: "The PTR can't be more than the MRP." });
      }
    });

// ---------------------------------------------------------------- damaged stock moves (MKT-04)

/** Mirrors DamagedMoveRequest; `most` is what the batch has in damaged stock (the API checks it again). */
export const damagedMoveForm = (most: string) =>
  z.object({
    qty: z
      .string()
      .trim()
      .refine((v) => /^[0-9]{1,9}(\.[0-9]{1,3})?$/.test(v) && units(v) > 0n, "Enter a quantity above zero, up to 3 decimals.")
      .refine((v) => !/^[0-9]{1,9}(\.[0-9]{1,3})?$/.test(v) || !/^[0-9]+(\.[0-9]{1,4})?$/.test(most) || units(v) <= units(most), "There isn't that much in damaged stock."),
    note: z.string().transform(tidy).pipe(z.string().min(3, "Give a reason of at least 3 characters.").max(200, "Keep the reason within 200 characters.")),
  });
