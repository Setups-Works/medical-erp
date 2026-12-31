import { z } from "zod";

// ---------------------------------------------------------------- sales targets (WHS-22): mirrors SalesTargetRules in marunthagam-api

export const TARGET_AMOUNT_PATTERN = /^(0|[1-9][0-9]{0,9})(\.[0-9]{1,2})?$/;
export const TARGET_AMOUNT_MESSAGE = "Enter a number above 0, with up to 2 decimals.";
export const TARGET_FROM_MESSAGE = "Enter a percent of the target above 0 and up to 1000.";
export const TARGET_REWARD_PERCENT_MESSAGE = "Enter a percent above 0 and up to 100.";
export const TARGET_NOTES_MAX = 200;
export const TARGET_MAX_SLABS = 10;
/** Longest numbers a percent can be and still be in range: compared as text-checked numbers, never used as money. */
const FROM_MAX = 1000;
const REWARD_PERCENT_MAX = 100;

const isAmount = (v: string) => TARGET_AMOUNT_PATTERN.test(v.trim()) && /[1-9]/.test(v);
const isUpTo = (v: string, max: number) => isAmount(v) && Number(v) <= max;

/** "" in an optional choice means none: every branch, no salesman, no incentive. */
export const salesTargetForm = z
  .object({
    scope: z.enum(["SALESMAN", "AREA", "COMPANY", "PRODUCT"]),
    salesmanId: z.string(),
    area: z.string(),
    manufacturerId: z.string(),
    itemId: z.string(),
    branchId: z.string(),
    measure: z.enum(["VALUE", "QTY"]),
    target: z.string().trim().refine(isAmount, TARGET_AMOUNT_MESSAGE),
    from: z.string().min(1, "Choose the first day."),
    to: z.string().min(1, "Choose the last day."),
    incentiveType: z.enum(["", "PERCENT_ALL", "PERCENT_BAND", "FIXED"]),
    slabs: z.array(z.object({ fromPercent: z.string().trim(), reward: z.string().trim() })).max(TARGET_MAX_SLABS, `Use up to ${TARGET_MAX_SLABS} slabs.`),
    notes: z.string().trim().max(TARGET_NOTES_MAX, `Use up to ${TARGET_NOTES_MAX} characters.`),
  })
  .superRefine((v, ctx) => {
    const fail = (path: (string | number)[], message: string) => ctx.addIssue({ code: z.ZodIssueCode.custom, path, message });
    if (v.scope === "SALESMAN" && !v.salesmanId) fail(["salesmanId"], "Choose a salesman.");
    if (v.scope === "AREA" && !v.area) fail(["area"], "Choose an area where you have customers.");
    if (v.scope === "COMPANY" && !v.manufacturerId) fail(["manufacturerId"], "Choose a company.");
    if (v.scope === "PRODUCT" && !v.itemId) fail(["itemId"], "Choose an active medicine.");
    if (v.measure === "QTY" && v.scope !== "PRODUCT") fail(["measure"], "Only a medicine's target can be in packs.");
    if (v.from && v.to && v.to < v.from) fail(["to"], "The last day can't be before the first day.");
    if (!v.incentiveType) return;
    if (!v.salesmanId) fail(["incentiveType"], "An incentive needs a salesman to pay it to.");
    if (v.incentiveType === "PERCENT_BAND" && v.measure === "QTY") fail(["incentiveType"], "A percent per slab needs a target in rupees.");
    if (v.slabs.length === 0) fail(["slabs"], "Add at least one slab.");
    v.slabs.forEach((s, i) => {
      if (!isUpTo(s.fromPercent, FROM_MAX)) fail(["slabs", i, "fromPercent"], TARGET_FROM_MESSAGE);
      else if (v.slabs.slice(0, i).some((o) => Number(o.fromPercent) === Number(s.fromPercent))) fail(["slabs", i, "fromPercent"], "Two slabs start at the same percent.");
      if (v.incentiveType === "FIXED" ? !isAmount(s.reward) : !isUpTo(s.reward, REWARD_PERCENT_MAX))
        fail(["slabs", i, "reward"], v.incentiveType === "FIXED" ? TARGET_AMOUNT_MESSAGE : TARGET_REWARD_PERCENT_MESSAGE);
    });
  });
export type SalesTargetValues = z.infer<typeof salesTargetForm>;
