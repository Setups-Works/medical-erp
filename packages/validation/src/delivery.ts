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
    pincode: z.string().trim().regex(/^([1-9][0-9]{5})?$/, "Enter a 6-digit PIN code."),
  })
  .refine((v) => v.billNo || v.amount, { path: ["amount"], message: "Enter the bill number or the amount." });
export type DeliveryOrderValues = z.infer<typeof deliveryOrderForm>;

const fleetName = (max: number) => z.string().trim().min(1, "Enter the name.").max(max, `Use up to ${max} characters.`);
const time = z.string().regex(/^([01][0-9]|2[0-3]):[0-5][0-9]$/, "Enter a time like 09:00.");
const amount = /^[0-9]{1,7}(\.[0-9]{1,2})?$/;

/** PIN codes typed one per line or with commas. */
export const pincodeList = (text: string) => [...new Set(text.split(/[\s,]+/).filter(Boolean))];

/** Fleet (DLV-03): the same limits as DeliveryFleetController. Dates may be empty. */
export const fleetRiderForm = z.object({ name: fleetName(100), phone, vehicleId: z.string(), shiftId: z.string(), licenceUntil: z.string(), active: z.boolean() });
export type FleetRiderValues = z.infer<typeof fleetRiderForm>;
export const fleetVehicleForm = z.object({
  name: fleetName(60),
  kind: z.string().min(1, "Choose the kind of vehicle."),
  registrationNo: z.string().trim().regex(/^([A-Za-z0-9 -]{4,20})?$/, "Enter a registration number like TN 09 AB 1234."),
  insuranceUntil: z.string(),
  pollutionUntil: z.string(),
  active: z.boolean(),
});
export type FleetVehicleValues = z.infer<typeof fleetVehicleForm>;
export const fleetShiftForm = z
  .object({ name: fleetName(60), startsAt: time, endsAt: time, days: z.array(z.number().int().min(1).max(7)).min(1, "Choose at least one day."), active: z.boolean() })
  .refine((v) => v.startsAt !== v.endsAt, { path: ["endsAt"], message: "The shift must end at another time than it starts." });
export type FleetShiftValues = z.infer<typeof fleetShiftForm>;
export const fleetZoneForm = z.object({
  name: fleetName(60),
  pincodes: z
    .string()
    .refine((v) => pincodeList(v).length > 0, { message: "Enter at least one PIN code." })
    .refine((v) => pincodeList(v).length <= 200, { message: "Enter up to 200 PIN codes." })
    .refine((v) => pincodeList(v).every((c) => /^[1-9][0-9]{5}$/.test(c)), { message: "Enter 6-digit PIN codes." }),
  charge: z.string().trim().min(1, "Enter the charge, or 0.").regex(amount, "Enter an amount."),
  freeFrom: z.string().trim().refine((v) => v === "" || amount.test(v), { message: "Enter an amount." }),
  active: z.boolean(),
});
export type FleetZoneValues = z.infer<typeof fleetZoneForm>;
