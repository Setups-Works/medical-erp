import { z } from "zod";

/** Offers and coupons (/crm/offers, CRM-05, PRC-15): mirrors OfferController / OfferService and the `offer` constraints (V202612301600). */
export const OFFER_KINDS = ["ITEM", "BILL", "BUY_GET", "COMBO"] as const;
export const OFFER_TARGETS = ["ITEM", "CATEGORY", "MANUFACTURER"] as const;
export const OFFER_NAME_MAX = 100;
export const OFFER_TARGETS_MAX = 200;

const AMOUNT = /^\d{1,10}(\.\d{1,2})?$/;
const positive = (v: string) => AMOUNT.test(v) && /[1-9]/.test(v);
const amount = z.string().trim().refine((v) => v === "" || positive(v), "Enter a number above 0, with up to 2 decimals.");
const wholeNumber = (max: number) => z.string().trim().refine((v) => v === "" || (/^\d{1,7}$/.test(v) && Number(v) >= 1 && Number(v) <= max), `Enter a whole number from 1 to ${max}.`);

const time = z.string().trim().refine((v) => v === "" || /^([01]\d|2[0-3]):[0-5]\d$/.test(v), "Enter a time like 14:30.");

export const offerTarget = z.object({ type: z.enum(OFFER_TARGETS), id: z.string().min(1), name: z.string(), qty: z.string().trim(), reward: z.boolean() });

export const offerForm = z
  .object({
    name: z.string().trim().min(1, "Enter a name, up to 100 characters.").max(OFFER_NAME_MAX, "Enter a name, up to 100 characters."),
    kind: z.enum(OFFER_KINDS, { message: "Choose the kind of offer." }),
    branchId: z.string(),
    priority: wholeNumber(999).refine((v) => v !== "", "Enter a whole number from 1 to 999."),
    combinable: z.boolean(),
    benefit: z.enum(["PERCENT", "AMOUNT"], { message: "Choose a percentage or an amount." }),
    value: z.string().trim().refine(positive, "Enter a number above 0, with up to 2 decimals."),
    maxDiscount: amount,
    minBill: amount,
    minQty: wholeNumber(9999),
    buyQty: wholeNumber(999),
    getQty: wholeNumber(999),
    nearExpiryDays: wholeNumber(730),
    validFrom: z.string().min(1, "Choose the first day."),
    validTo: z.string(),
    weekdays: z.array(z.number().int().min(1).max(7)).min(1, "Choose at least one day of the week."),
    fromTime: time,
    toTime: time,
    segmentId: z.string(),
    spendDays: wholeNumber(3650),
    spendMin: amount,
    couponCode: z.string().trim().refine((v) => v === "" || /^[A-Za-z0-9-]{3,20}$/.test(v), "Use 3 to 20 letters, digits or hyphens."),
    maxUses: wholeNumber(1_000_000),
    maxUsesPerCustomer: wholeNumber(1000),
    targets: z.array(offerTarget).max(OFFER_TARGETS_MAX, `Choose up to ${OFFER_TARGETS_MAX}.`),
    active: z.boolean(),
  })
  .superRefine((v, ctx) => {
    const fail = (path: string, message: string) => ctx.addIssue({ code: z.ZodIssueCode.custom, path: [path], message });
    if ((v.kind === "BUY_GET" || v.benefit === "PERCENT") && positive(v.value) && Number(v.value) > 100) fail("value", "Enter a percentage above 0, up to 100.");
    // ISO dates and 24-hour times compare correctly as text.
    if (v.validTo && v.validTo < v.validFrom) fail("validTo", "The end date can't be before the start date.");
    if (Boolean(v.fromTime) !== Boolean(v.toTime) || (v.fromTime && v.fromTime.padStart(5, "0") >= v.toTime.padStart(5, "0"))) fail("toTime", "Enter both times, the end after the start.");
    if (Boolean(v.spendDays) !== Boolean(v.spendMin)) fail(v.spendMin ? "spendDays" : "spendMin", "Enter both the amount and the number of days.");
    if (v.kind === "BUY_GET") {
      if (!v.buyQty) fail("buyQty", "Enter a whole number from 1 to 999.");
      if (!v.getQty) fail("getQty", "Enter a whole number from 1 to 999.");
    }
    if (v.kind === "COMBO") {
      if (v.targets.filter((t) => t.type === "ITEM").length < 2) fail("targets", "Choose at least two medicines for a combo.");
      else if (v.targets.some((t) => !/^[1-9]\d{0,2}$/.test(t.qty))) fail("targets", "Enter how many packs of each medicine, from 1 to 999.");
    }
  });
export type OfferValues = z.infer<typeof offerForm>;
export type OfferTargetValues = z.infer<typeof offerTarget>;
