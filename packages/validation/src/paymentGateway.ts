import { z } from "zod";

/** Payment link provider keys (ADM-01). */
export const paymentGatewayForm = z.object({
  keyId: z.string().trim().regex(/^rzp_(test|live)_[A-Za-z0-9]{6,40}$/, "Enter the key id, starting rzp_test_ or rzp_live_."),
  keySecret: z.string().trim().min(1, "Enter the key secret.").max(200),
  enabled: z.boolean(),
});
export type PaymentGatewayValues = z.infer<typeof paymentGatewayForm>;
