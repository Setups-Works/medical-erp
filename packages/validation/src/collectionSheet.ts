import { z } from "zod";

// ---------------------------------------------------------------- collection sheet (WHS-21): mirrors CollectionRules in marunthagam-api

export const COLLECTION_NOTES_DEFAULT_MAX = 300;
export const COLLECTION_REFERENCE_DEFAULT_MAX = 40;
export const COLLECTION_ENTRY_NOTE_DEFAULT_MAX = 200;
export const COLLECTION_REASON_DEFAULT_MAX = 200;
/** An amount above 0 with up to 4 decimals, as plain text (never a JS number). */
export const COLLECTION_AMOUNT_PATTERN = /^[0-9]{1,14}(\.[0-9]{1,4})?$/;
const AMOUNT_MESSAGE = "Enter an amount above 0, with up to 4 decimals.";

/** a > b for plain decimal text, in ten-thousandths: no floating point near money. */
function exceeds(a: string, b: string): boolean {
  const scaled = (v: string) => {
    const [whole = "0", frac = ""] = v.split(".");
    return BigInt(whole) * 10000n + BigInt((frac + "0000").slice(0, 4));
  };
  return scaled(a) > scaled(b);
}

type Limits = { notesMaxLength?: number; referenceMaxLength?: number; entryNoteMaxLength?: number; reasonMaxLength?: number };

/** The new sheet: who collects, an optional note. The bills are chosen beside the form and checked by the screen (at least one). */
export function newCollectionSheetFormFor(limits: Limits = {}) {
  const max = limits.notesMaxLength ?? COLLECTION_NOTES_DEFAULT_MAX;
  return z.object({
    salesmanId: z.string().min(1, "Choose who will collect."),
    branchId: z.string(),
    notes: z.string().trim().max(max, `Use at most ${max} characters.`),
  });
}
export type NewCollectionSheetForm = z.input<ReturnType<typeof newCollectionSheetFormFor>>;

/** A collection the collector brought back: the amount may not exceed what is left on the bill (the screen passes it), the date is between the sheet date and today. */
export function collectionEntryFormFor(limits: Limits & { remaining?: string; sheetDate?: string; today?: string } = {}) {
  const ref = limits.referenceMaxLength ?? COLLECTION_REFERENCE_DEFAULT_MAX;
  const note = limits.entryNoteMaxLength ?? COLLECTION_ENTRY_NOTE_DEFAULT_MAX;
  return z
    .object({
      amount: z
        .string()
        .trim()
        .refine((v) => COLLECTION_AMOUNT_PATTERN.test(v) && /[1-9]/.test(v), AMOUNT_MESSAGE),
      collectedOn: z.string().refine((v) => /^\d{4}-\d{2}-\d{2}$/.test(v), "Pick the date it was collected."),
      reference: z.string().trim().max(ref, `Use at most ${ref} characters.`),
      note: z.string().trim().max(note, `Use at most ${note} characters.`),
    })
    .superRefine((v, ctx) => {
      if (limits.sheetDate && v.collectedOn && v.collectedOn < limits.sheetDate) ctx.addIssue({ code: "custom", path: ["collectedOn"], message: "The date can't be before the sheet date." });
      if (limits.today && v.collectedOn > limits.today) ctx.addIssue({ code: "custom", path: ["collectedOn"], message: "The date can't be in the future." });
      if (limits.remaining && COLLECTION_AMOUNT_PATTERN.test(v.amount.trim()) && exceeds(v.amount.trim(), limits.remaining)) {
        ctx.addIssue({ code: "custom", path: ["amount"], message: `At most ${limits.remaining} is left on this bill.` });
      }
    });
}
export type CollectionEntryForm = z.input<ReturnType<typeof collectionEntryFormFor>>;

/** Cancel an open sheet: a reason is needed. */
export function cancelCollectionSheetFormFor(reasonMax = COLLECTION_REASON_DEFAULT_MAX) {
  return z.object({ reason: z.string().trim().min(1, "Give a reason.").max(reasonMax, `Use at most ${reasonMax} characters.`) });
}
