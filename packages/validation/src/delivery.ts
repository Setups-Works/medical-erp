import { z } from "zod";

const phone = z.string().trim().regex(/^[6-9][0-9]{9}$/, "Enter a 10-digit mobile number.");

/** A home delivery rider (DLV-01). */
export const deliveryRiderForm = z.object({ name: z.string().trim().min(1, "Enter the name.").max(100), phone });

/** A home delivery order: a posted bill's number, or the amount. */
export const deliveryOrderForm = z
  .object({
    billNo: z.string().trim().max(40),
    customerName: z.string().trim().min(1, "Enter the name.").max(200),
    phone,
    address: z.string().trim().min(1, "Enter the address.").max(500),
    amount: z.string().trim().regex(/^([0-9]{1,13}(\.[0-9]{1,2})?)?$/, "Enter an amount."),
    cashOnDelivery: z.boolean(),
  })
  .refine((v) => v.billNo || v.amount, { path: ["amount"], message: "Enter the bill number or the amount." });
export type DeliveryOrderValues = z.infer<typeof deliveryOrderForm>;
