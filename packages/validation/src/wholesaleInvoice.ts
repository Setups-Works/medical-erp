/**
 * Wholesale invoice (WHS-16 dispatch details): mirrors WholesaleInvoiceService. Every field is optional; the order date needs an order number, the L.R. date an L.R. number;
 * the vehicle is 4 to 15 letters, digits, spaces or hyphens; cases are a whole number 1 to 100000; the weight is kg above 0 with up to 3 decimals.
 */
import { z } from "zod";

export const VEHICLE_PATTERN = /^[A-Z0-9][A-Z0-9 -]{3,14}$/i;
const noControl = (v: string) => !/\p{Cc}/u.test(v);
const day = z.string().refine((v) => v === "" || /^\d{4}-\d{2}-\d{2}$/.test(v), "Pick a date.");

export const dispatchForm = z
  .object({
    orderNo: z.string().trim().max(40, "Use up to 40 characters.").refine(noControl, "Use one line."),
    orderDate: day,
    lrNo: z.string().trim().max(30, "Use up to 30 characters.").refine(noControl, "Use one line."),
    lrDate: day,
    transporterName: z.string().trim().max(200, "Use up to 200 characters.").refine(noControl, "Use one line."),
    vehicleNo: z.string().trim().refine((v) => v === "" || VEHICLE_PATTERN.test(v), "Enter the vehicle number with letters and digits only, 4 to 15 characters."),
    cases: z.string().trim().refine((v) => v === "" || (/^[1-9][0-9]{0,5}$/.test(v) && Number(v) <= 100000), "Enter a whole number, 1 to 100000."),
    weightKg: z.string().trim().refine((v) => v === "" || (/^(0|[1-9][0-9]{0,5})(\.[0-9]{1,3})?$/.test(v) && Number(v) > 0), "Enter the weight in kg, above 0 with up to 3 decimals."),
  })
  .superRefine((v, ctx) => {
    if (v.orderDate !== "" && v.orderNo === "") ctx.addIssue({ code: "custom", path: ["orderNo"], message: "Enter the order number as well, or leave the order date out." });
    if (v.lrDate !== "" && v.lrNo === "") ctx.addIssue({ code: "custom", path: ["lrNo"], message: "Enter the L.R. number as well, or leave the L.R. date out." });
  });
export type DispatchForm = z.input<typeof dispatchForm>;
