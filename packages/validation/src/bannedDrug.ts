/**
 * Banned and recalled drugs (/compliance/banned-drugs, CAT-12, CMP-06). Mirrors BannedDrugController.BannedDrugRequest /
 * BannedDrugLiftRequest, BannedDrugRules and the `compliance_banned_drug` table in marunthagam-api, with the same words. The
 * list is kept by the pharmacy from official notices; every rule here is the builder's choice, Prakalya to confirm (R-28).
 * That the medicine exists and the notice is not already on the list are the API's answers.
 */
import { z } from "zod";

export const BANNED_DRUG_KINDS = ["BANNED", "RECALLED"] as const;

export const BANNED_DRUG_MESSAGES = {
  kind: "Choose banned or recalled.",
  title: "Enter what is banned or recalled.",
  titleLong: "Keep the name under 200 characters.",
  batchLong: "Keep the batch number under 40 characters.",
  referenceNo: "Enter the gazette or notice number.",
  referenceLong: "Keep the notice number under 100 characters.",
  notifiedOn: "Enter the notice date.",
  notifiedFuture: "The notice date can't be in the future.",
  sourceLong: "Keep the source under 300 characters.",
  reasonLong: "Keep the reason under 300 characters.",
  batchOnlyForRecall: "A batch number can only be given for a recall.",
  control: "Remove line breaks and other control characters.",
  liftedOn: "Enter the date it was lifted.",
  liftedFuture: "The date it was lifted can't be in the future.",
  liftedBeforeNotice: "The date it was lifted can't be before the notice date.",
  liftNote: "Write a note of 3 to 200 characters.",
} as const;

const DATE_PATTERN = /^\d{4}-\d{2}-\d{2}$/;
// eslint-disable-next-line no-control-regex
const noControlChars = /^[^\u0000-\u001f\u007f-\u009f]*$/;

/** Trimmed, runs of spaces collapsed (as BannedDrugRules.tidy). */
const text = (max: number, tooLong: string) =>
  z
    .string()
    .transform((v) => v.trim().replace(/[ ]+/g, " "))
    .pipe(z.string().max(max, tooLong).regex(noControlChars, BANNED_DRUG_MESSAGES.control));

/** Today as yyyy-MM-dd in the browser's local time (a calendar day, not an instant). */
function localToday(now: Date = new Date()): string {
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

export const bannedDrugForm = z
  .object({
    kind: z.enum(BANNED_DRUG_KINDS, { message: BANNED_DRUG_MESSAGES.kind }),
    title: text(200, BANNED_DRUG_MESSAGES.titleLong).refine((v) => v !== "", BANNED_DRUG_MESSAGES.title),
    /** The linked medicine's id, or "" for none. */
    itemId: z.string().refine((v) => v === "" || z.string().uuid().safeParse(v).success, "Choose a medicine from your list."),
    batchNo: text(40, BANNED_DRUG_MESSAGES.batchLong),
    referenceNo: text(100, BANNED_DRUG_MESSAGES.referenceLong).refine((v) => v !== "", BANNED_DRUG_MESSAGES.referenceNo),
    notifiedOn: z
      .string()
      .trim()
      .refine((v) => DATE_PATTERN.test(v), BANNED_DRUG_MESSAGES.notifiedOn)
      // yyyy-MM-dd strings compare correctly as text.
      .refine((v) => !DATE_PATTERN.test(v) || v <= localToday(), BANNED_DRUG_MESSAGES.notifiedFuture),
    sourceNote: text(300, BANNED_DRUG_MESSAGES.sourceLong),
    reason: text(300, BANNED_DRUG_MESSAGES.reasonLong),
  })
  .superRefine((v, ctx) => {
    if (v.kind !== "RECALLED" && v.batchNo !== "") {
      ctx.addIssue({ code: z.ZodIssueCode.custom, path: ["batchNo"], message: BANNED_DRUG_MESSAGES.batchOnlyForRecall });
    }
  });
export type BannedDrugForm = z.input<typeof bannedDrugForm>;
export type BannedDrugValues = z.output<typeof bannedDrugForm>;

/** Lifting: the date is not in the future and not before the notice date (`notifiedOn` of the entry, passed in). */
export const bannedDrugLiftForm = (notifiedOn: string) =>
  z.object({
    liftedOn: z
      .string()
      .trim()
      .refine((v) => DATE_PATTERN.test(v), BANNED_DRUG_MESSAGES.liftedOn)
      .refine((v) => !DATE_PATTERN.test(v) || v <= localToday(), BANNED_DRUG_MESSAGES.liftedFuture)
      .refine((v) => !DATE_PATTERN.test(v) || v >= notifiedOn, BANNED_DRUG_MESSAGES.liftedBeforeNotice),
    note: text(200, BANNED_DRUG_MESSAGES.liftNote).refine((v) => v.length >= 3, BANNED_DRUG_MESSAGES.liftNote),
  });
export type BannedDrugLiftForm = z.input<ReturnType<typeof bannedDrugLiftForm>>;
export type BannedDrugLiftValues = z.output<ReturnType<typeof bannedDrugLiftForm>>;
