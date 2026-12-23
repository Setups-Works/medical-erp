import { z } from "zod";

/** Gift vouchers and flash sales (/crm/vouchers, CRM-09): mirrors GiftVoucherController / GiftVoucherService, OfferService (kind FLASH) and the constraints of V202612302000. */
export const VOUCHER_CODE_LENGTH = 12;

const MONEY = /^\d{1,9}(\.\d{1,2})?$/;
const positive = (v: string) => MONEY.test(v) && /[1-9]/.test(v);
const oneLine = (max: number) => z.string().trim().max(max, `Keep this to ${max} characters.`).refine((v) => !/\p{Cc}/u.test(v), "Use one line only.");
const reason = oneLine(200).refine((v) => v.length >= 3, "Write a reason of 3 to 200 characters.");
const tender = z.string().min(1, "Choose how the money moves.");

/** What was typed or scanned without spaces and hyphens, or null when it can't be a voucher code (no I, O, 0 or 1). */
export function voucherCode(typed: string): string | null {
  const code = typed.replace(/[\s-]/g, "").toUpperCase();
  return /^[A-HJ-NP-Z2-9]{12}$/.test(code) ? code : null;
}

/** `max` comes from the business setting, `today` is the pharmacy's day. */
export const giftVoucherForm = (max: string, today: string) =>
  z.object({
    branchId: z.string().min(1, "Choose a branch."),
    value: z.string().trim().refine((v) => positive(v) && Number(v) <= Number(max), `Enter an amount above 0, up to ${max}, with up to 2 decimals.`),
    tender,
    reference: oneLine(40),
    recipient: oneLine(100),
    expiresOn: z.string().refine((v) => v > today, "Choose a last day after today."),
  });
export type GiftVoucherValues = z.infer<ReturnType<typeof giftVoucherForm>>;

export const giftVoucherRefundForm = z.object({ tender, reference: oneLine(40), reason });
export type GiftVoucherRefundValues = z.infer<typeof giftVoucherRefundForm>;

export const giftVoucherExtendForm = (present: string, today: string) =>
  z.object({ expiresOn: z.string().refine((v) => v > present && v > today, "Choose a day after today and after the present last day."), reason });
export type GiftVoucherExtendValues = z.infer<ReturnType<typeof giftVoucherExtendForm>>;

const clock = z.string().trim().regex(/^([01]\d|2[0-3]):[0-5]\d$/, "Enter a time like 18:00.");
const limit = (max: number) => z.string().trim().refine((v) => v === "" || (/^\d{1,7}$/.test(v) && Number(v) >= 1 && Number(v) <= max), `Enter a whole number from 1 to ${max}.`);

/** One stretch of time and a price a pack for each medicine. */
export const flashSaleForm = z
  .object({
    name: z.string().trim().min(1, "Enter a name, up to 100 characters.").max(100, "Enter a name, up to 100 characters."),
    branchId: z.string(),
    validFrom: z.string().min(1, "Choose the day it starts."),
    fromTime: clock,
    validTo: z.string().min(1, "Choose the day it ends."),
    toTime: clock,
    combinable: z.boolean(),
    maxUses: limit(1_000_000),
    maxUsesPerCustomer: limit(1000),
    active: z.boolean(),
    items: z.array(z.object({ id: z.string().min(1), name: z.string(), price: z.string().trim() })).min(1, "Choose at least one medicine.").max(200, "Choose up to 200 medicines."),
  })
  .superRefine((v, ctx) => {
    const fail = (path: string, message: string) => ctx.addIssue({ code: z.ZodIssueCode.custom, path: [path], message });
    // ISO dates and 24-hour times compare correctly as text.
    if (`${v.validFrom} ${v.fromTime}` >= `${v.validTo} ${v.toTime}`) fail("toTime", "The end must be after the start.");
    if (v.items.some((i) => !positive(i.price))) fail("items", "Enter the price of a pack for every medicine, above 0, with up to 2 decimals.");
  });
export type FlashSaleValues = z.infer<typeof flashSaleForm>;
