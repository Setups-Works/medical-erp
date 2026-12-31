import { z } from "zod";

/** Payment link provider keys (ADM-01). */
export const paymentGatewayForm = z.object({
  keyId: z.string().trim().regex(/^rzp_(test|live)_[A-Za-z0-9]{6,40}$/, "Enter the key id, starting rzp_test_ or rzp_live_."),
  keySecret: z.string().trim().min(1, "Enter the key secret.").max(200),
  enabled: z.boolean(),
});
const REFUND_REASON_MAX = 200;

/** POS-08: money sent back through Razorpay. How much may go back is the server's answer. */
export const onlineRefundForm = z.object({
  amount: z.string().trim().regex(/^\d{1,9}(\.\d{1,2})?$/, "Enter an amount with up to 2 decimals.").refine((v) => !/^0+(\.\d+)?$/.test(v), "Razorpay sends back ₹1 or more."),
  creditNoteId: z.string(),
  reason: z.string().trim().min(1, "Say why the money goes back.").max(REFUND_REASON_MAX, `Use up to ${REFUND_REASON_MAX} characters.`),
});
export type OnlineRefundValues = z.infer<typeof onlineRefundForm>;

export type PaymentGatewayValues = z.infer<typeof paymentGatewayForm>;
