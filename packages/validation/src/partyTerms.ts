import { z } from "zod";

/** Customer groups (PTY-12) and opening balances (PTY-10). Money and percent stay decimal text; mirrors the API. */

const MONEY = /^\d{1,12}(\.\d{1,2})?$/;
const PERCENT = /^\d{1,3}(\.\d{1,2})?$/;

const optionalMoney = z.string().trim().refine((v) => v === "" || MONEY.test(v), "Enter an amount in rupees, with up to 2 decimals.");

export const customerGroupForm = z.object({
  name: z.string().trim().min(1, "Enter a name.").max(100, "Keep it under 100 characters."),
  // Number() only bounds an already pattern-checked percent; nothing is calculated with it.
  discountPct: z.string().trim().refine((v) => v === "" || (PERCENT.test(v) && Number(v) <= 100), "Enter a discount from 0 to 100, with up to 2 decimals."),
  maxDiscountPct: z.string().trim().refine((v) => v === "" || (PERCENT.test(v) && Number(v) <= 100), "Enter a maximum discount from 0 to 100, with up to 2 decimals."),
  creditLimit: optionalMoney,
  creditDays: z.string().trim().refine((v) => v === "" || (/^\d{1,3}$/.test(v) && Number(v) <= 365), "Enter credit days from 0 to 365."),
  active: z.boolean(),
  // Both optional: the choices come from GET /customer-groups/options.
  groupType: z.string().max(20),
  priceListId: z.string(),
});

export const openingBalanceForm = z
  .object({ amount: optionalMoney, side: z.enum(["DR", "CR", ""]) })
  .refine((v) => v.amount === "" || /^0+(\.0+)?$/.test(v.amount) || v.side !== "", { path: ["side"], message: "Choose Dr or Cr." });

export type CustomerGroupFormValues = z.infer<typeof customerGroupForm>;
export type OpeningBalanceFormValues = z.infer<typeof openingBalanceForm>;

/** A party's default discounts (PTY-27): blank clears; 0 to 100 with up to 2 decimals. */
const partyPercent = z.string().trim().refine((v) => v === "" || (PERCENT.test(v) && Number(v) <= 100), "Enter a percentage from 0 to 100, with up to 2 decimals.");

export const partyDiscountsForm = z.object({
  discountPct: partyPercent,
  cashDiscountPct: partyPercent,
  specialDiscountPct: partyPercent,
  maxDiscountPct: partyPercent,
});

export type PartyDiscountsFormValues = z.infer<typeof partyDiscountsForm>;

/**
 * A party's default transport (PTY-26): transporter, transport mode and vehicle type. The values are options the API
 * serves (never listed here), so the form only checks their shape; blank clears that default. Mirrors the API's message.
 */
const OPTION_CODE = /^[A-Z0-9_]*$/;

export const partyTransportForm = z.object({
  transporterId: z.string().trim(),
  transportMode: z.string().trim().refine((v) => OPTION_CODE.test(v) && v.length <= 50, "Choose a transport mode from the list."),
  vehicleType: z.string().trim().refine((v) => OPTION_CODE.test(v) && v.length <= 50, "Choose a vehicle type from the list."),
});

export type PartyTransportFormValues = z.infer<typeof partyTransportForm>;
