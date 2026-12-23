import { z } from "zod";

/** Online orders (OMN-02, OMN-03, OMN-04, INT-06). */
export const onlineChannelForm = z
  .object({
    enabled: z.boolean(),
    branchId: z.string().min(1, "Choose the branch that fulfils these orders."),
    rxAlways: z.boolean(),
    rulesConfirmed: z.boolean(),
    stockFeedUrl: z.string().trim().max(500).refine((v) => v === "" || /^https:\/\/\S+$/.test(v), "Give a public https address."),
    authHeader: z.string().trim().max(60).regex(/^$|^[A-Za-z][A-Za-z0-9-]*$/, "Letters, digits and hyphens only."),
    key: z.string().trim().max(500),
  })
  .refine((v) => !v.enabled || v.rulesConfirmed, { path: ["rulesConfirmed"], message: "Confirm that you have checked you may take orders this way." })
  .refine((v) => v.stockFeedUrl === "" || v.authHeader !== "", { path: ["authHeader"], message: "Give the header the channel expects the key in." });

export const shopOrderForm = z.object({
  name: z.string().trim().min(1, "Enter your name.").max(100),
  phone: z.string().trim().regex(/^\+?[0-9]{10,14}$/, "Enter a phone number of 10 to 14 digits."),
  address: z.string().trim().max(500),
  note: z.string().trim().max(1000),
});
