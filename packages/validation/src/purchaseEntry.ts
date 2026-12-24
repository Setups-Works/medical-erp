import { z } from "zod";

/** Purchase invoice entry (/purchase/invoices/new). Mirrors the API: money and quantities stay decimal text. */

const money = /^\d{1,9}(\.\d{1,4})?$/;
const quantity = /^\d{1,9}(\.\d{1,3})?$/;
const positive = (v: string) => !/^0+(\.0+)?$/.test(v);
// Number() only bounds pattern-checked values; nothing is calculated with it.
const percent = z.string().trim().refine((v) => v === "" || (/^\d{1,3}(\.\d{1,2})?$/.test(v) && Number(v) <= 100), "0 to 100.");
const charge = z.string().trim().refine((v) => v === "" || /^\d{1,9}(\.\d{1,2})?$/.test(v), "Rupees, up to 2 decimals.");
const optionalMoney = z.string().trim().refine((v) => v === "" || money.test(v), "Check the amount.");

/** Last day of the printed expiry month, as yyyy-mm; null when not MM/YYYY. */
export const expiryMonth = (v: string) => {
  const m = /^(\d{1,2})\/(\d{4})$/.exec(v.trim());
  if (!m || Number(m[1]) < 1 || Number(m[1]) > 12) return null;
  return `${m[2]}-${String(m[1]).padStart(2, "0")}`;
};

export const purchaseLineForm = z
  .object({
    itemId: z.string().min(1, "Choose a medicine."),
    itemName: z.string(),
    batchNo: z.string().trim().min(1, "Enter the batch.").max(40, "Up to 40."),
    expiry: z.string().trim().refine((v) => expiryMonth(v) !== null, "MM/YYYY"),
    qty: z.string().trim().refine((v) => quantity.test(v) && positive(v), "Above 0."),
    freeQty: z.string().trim().refine((v) => v === "" || quantity.test(v), "Check the quantity."),
    rate: z.string().trim().refine((v) => money.test(v), "Enter the rate."),
    mrp: z.string().trim().refine((v) => money.test(v) && positive(v), "Enter the MRP."),
    ptr: optionalMoney,
    pts: optionalMoney,
    sellingRate: optionalMoney,
    schemePct: percent,
    discountPct: percent,
    cashDiscountPct: percent,
    specialDiscountPct: percent,
  })
  .refine((v) => !money.test(v.sellingRate) || !money.test(v.mrp) || Number(v.sellingRate) <= Number(v.mrp), { path: ["sellingRate"], message: "Not above MRP." });

export const purchaseEntryForm = z.object({
  supplierId: z.string().min(1, "Choose a supplier."),
  branchId: z.string(),
  supplierInvoiceNo: z.string().trim().min(1, "Enter the supplier's invoice number.").max(40, "Up to 40 characters."),
  supplierInvoiceDate: z.string().min(1, "Enter the invoice date."),
  notes: z.string().trim().max(500, "Keep the notes under 500 characters."),
  freight: charge,
  otherCharges: charge,
  lines: z.array(purchaseLineForm).min(1, "Add at least one medicine."),
});

export type PurchaseEntryForm = z.infer<typeof purchaseEntryForm>;
export type PurchaseLineForm = z.infer<typeof purchaseLineForm>;

/** A distributor rate contract (PTY-14): at least one term, dates in order, a scheme as a pair. Mirrors the API. */
const plainMoney = z.string().trim().refine((v) => v === "" || (/^\d{1,9}(\.\d{1,4})?$/.test(v) && !/^0+(\.0+)?$/.test(v)), "Above 0, up to 4 decimals.");
const schemeQty = z.string().trim().refine((v) => v === "" || (/^\d{1,5}(\.\d{1,3})?$/.test(v) && !/^0+(\.0+)?$/.test(v)), "Above 0.");
export const rateContractForm = z
  .object({
    itemId: z.string().min(1, "Choose a medicine."),
    itemName: z.string(),
    agreedRate: plainMoney,
    discountPct: percent,
    schemeBuy: schemeQty,
    schemeFree: schemeQty,
    creditDays: z.string().trim().refine((v) => v === "" || (/^\d{1,3}$/.test(v) && Number(v) <= 365), "0 to 365."),
    validFrom: z.string().min(1, "Enter the start date."),
    validTo: z.string(),
  })
  .refine((v) => (v.schemeBuy === "") === (v.schemeFree === ""), { path: ["schemeFree"], message: "Enter both the quantity bought and the free quantity." })
  .refine((v) => v.validTo === "" || v.validTo >= v.validFrom, { path: ["validTo"], message: "Not before the start." })
  .refine((v) => v.agreedRate !== "" || (v.discountPct !== "" && Number(v.discountPct) > 0) || v.schemeBuy !== "" || v.creditDays !== "", { path: ["agreedRate"], message: "Agree at least one term." });

export type RateContractForm = z.infer<typeof rateContractForm>;
