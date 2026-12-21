import { z } from "zod";

/** Price lists (PRC-02): a list's name and one selling rate before GST. Mirrors the API; rates stay decimal text. */
const RATE = /^\d{1,10}(\.\d{1,4})?$/;

export const priceListForm = z.object({ name: z.string().trim().min(1, "Enter a name.").max(80, "Enter a name of up to 80 characters."), active: z.boolean() });

export const priceRateForm = z.object({
  rate: z.string().trim().refine((v) => RATE.test(v) && /[1-9]/.test(v), "Enter a rate above zero, with up to 4 decimals."),
});

export type PriceListFormValues = z.infer<typeof priceListForm>;
export type PriceRateFormValues = z.infer<typeof priceRateForm>;
