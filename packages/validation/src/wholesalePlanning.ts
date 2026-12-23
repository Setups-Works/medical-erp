import { z } from "zod";

const text = (max: number, label: string) => z.string().trim().min(1, `Enter the ${label}.`).max(max, `At most ${max} characters.`);
const money = z.string().trim().regex(/^\d{1,13}(\.\d{1,4})?$/, "Enter the amount as a number.");
const date = z.string().regex(/^\d{4}-\d{2}-\d{2}$/, "Choose a date.");
const choice = z.string().min(1, "Choose one.");

export const routeForm = z.object({ name: text(100, "route name") });
export const deliveryTripForm = z.object({ date, routeId: choice, vehicleNo: text(20, "vehicle number"), driver: text(100, "driver") });
export const schemeClaimForm = z.object({ manufacturerId: choice, claimed: money.refine((v) => /[1-9]/.test(v), "The amount must be above zero.") });
export const schemeSettleForm = z.object({ received: money, reference: text(60, "reference") });
