import { z } from "zod";
import { SALES_ORDER_QTY_PATTERN } from "./salesOrder";

// ---------------------------------------------------------------- delivery challan (DOC-01, WHS-05, WHS-20): mirrors DeliveryChallanRules in marunthagam-api

export const CHALLAN_PARCELS_MAX = 999;
export const CHALLAN_DEFAULT_NOTES_MAX = 500;
export const CHALLAN_DEFAULT_REASON_MAX = 200;
export const CHALLAN_LR_MAX = 30;
export const CHALLAN_RECEIVED_BY_MAX = 100;
/** Vehicle number: 4 to 15 letters, digits, spaces or hyphens, starting with a letter or digit (the API upper-cases it). */
export const CHALLAN_VEHICLE_PATTERN = /^[A-Za-z0-9][A-Za-z0-9 -]{3,14}$/;
export const CHALLAN_VEHICLE_MESSAGE = "Enter the vehicle number with 4 to 15 letters or digits, e.g. TN 09 AB 1234.";
const QTY_MESSAGE = "Enter a quantity above 0 and below 100000, with up to 3 decimals.";
const FREE_MESSAGE = "Enter a free quantity of 0 or more and below 100000, with up to 3 decimals.";

const hasNonZeroDigit = (v: string) => /[1-9]/.test(v);
const isoDate = z.string().refine((v) => v === "" || /^\d{4}-\d{2}-\d{2}$/.test(v), "Pick a valid date.");

/** The pack form: one row per order line with the quantity to pack now (0 or empty = leave it for a later challan). */
export function challanFormFor(limits: { notesMaxLength?: number } = {}) {
  const notesMax = limits.notesMaxLength ?? CHALLAN_DEFAULT_NOTES_MAX;
  const line = z.object({
    orderLineId: z.string().min(1),
    itemName: z.string(),
    qty: z.string().trim().refine((v) => v === "" || v === "0" || (SALES_ORDER_QTY_PATTERN.test(v) && hasNonZeroDigit(v)), QTY_MESSAGE),
    freeQty: z.string().trim().refine((v) => v === "" || SALES_ORDER_QTY_PATTERN.test(v), FREE_MESSAGE),
  });
  return z
    .object({
      orderId: z.string().min(1, "Choose the order to pack."),
      parcels: z
        .string()
        .trim()
        .refine((v) => /^[1-9][0-9]{0,2}$/.test(v), `Enter the number of parcels, from 1 to ${CHALLAN_PARCELS_MAX}.`),
      notes: z.string().trim().max(notesMax, `Use at most ${notesMax} characters.`),
      lines: z.array(line),
    })
    .superRefine((v, ctx) => {
      const packing = v.lines.filter((l) => l.qty !== "" && l.qty !== "0" || l.freeQty !== "" && l.freeQty !== "0");
      if (packing.length === 0) ctx.addIssue({ code: "custom", path: ["lines"], message: "Enter the quantity to pack for at least one medicine." });
      v.lines.forEach((l, i) => {
        if ((l.qty === "" || l.qty === "0") && l.freeQty !== "" && l.freeQty !== "0") ctx.addIssue({ code: "custom", path: ["lines", i, "qty"], message: "Free quantity needs a quantity to go with it." });
      });
    });
}
export type ChallanForm = z.input<ReturnType<typeof challanFormFor>>;
export type ChallanValues = z.output<ReturnType<typeof challanFormFor>>;

/** Dispatch: everything optional (own delivery needs none); an L.R. date needs an L.R. number and is not before the challan date. */
export function dispatchChallanFormFor(challanDate: string) {
  return z
    .object({
      transporterId: z.string(),
      vehicleNo: z.string().trim().refine((v) => v === "" || CHALLAN_VEHICLE_PATTERN.test(v), CHALLAN_VEHICLE_MESSAGE),
      lrNo: z.string().trim().max(CHALLAN_LR_MAX, `Use at most ${CHALLAN_LR_MAX} characters.`),
      lrDate: isoDate,
    })
    .superRefine((v, ctx) => {
      if (v.lrDate && !v.lrNo) ctx.addIssue({ code: "custom", path: ["lrNo"], message: "Enter the L.R. number as well, or leave the L.R. date out." });
      if (v.lrDate && challanDate && v.lrDate < challanDate) ctx.addIssue({ code: "custom", path: ["lrDate"], message: "The L.R. date can't be before the challan date." });
    });
}
export type DispatchChallanForm = z.input<ReturnType<typeof dispatchChallanFormFor>>;

/** Adding or correcting the L.R. number of a dispatched challan: the number is required. */
export function lrChallanFormFor(challanDate: string) {
  return z.object({
    lrNo: z.string().trim().min(1, "Enter the L.R. number.").max(CHALLAN_LR_MAX, `Use at most ${CHALLAN_LR_MAX} characters.`),
    lrDate: isoDate.refine((v) => v === "" || !challanDate || v >= challanDate, "The L.R. date can't be before the challan date."),
  });
}
export type LrChallanForm = z.input<ReturnType<typeof lrChallanFormFor>>;

export const deliverChallanForm = z.object({ receivedBy: z.string().trim().min(1, "Enter who received the parcels.").max(CHALLAN_RECEIVED_BY_MAX, `Use at most ${CHALLAN_RECEIVED_BY_MAX} characters.`) });
export type DeliverChallanForm = z.input<typeof deliverChallanForm>;

export function cancelChallanFormFor(reasonMax: number = CHALLAN_DEFAULT_REASON_MAX) {
  return z.object({ reason: z.string().trim().min(1, "Say why you are cancelling this challan.").max(reasonMax, `Use at most ${reasonMax} characters.`) });
}
export type CancelChallanForm = z.input<ReturnType<typeof cancelChallanFormFor>>;
