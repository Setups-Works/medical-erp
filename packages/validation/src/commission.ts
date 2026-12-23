import { z } from "zod";

const amount = z.string().regex(/^\d{1,10}(\.\d{1,2})?$/, "Enter an amount.");

/** A commission voucher (RPT-21): a salesman's or listed agent's figures come from the server, others are typed. */
export const commissionForm = z
  .object({
    payeeType: z.enum(["SALESMAN", "AGENT"]),
    /** An agent's commission is on sales or on purchases; a salesman's is on sales. */
    side: z.enum(["SALES", "PURCHASE"]),
    salesmanId: z.string(),
    /** An agent of the master, or "" to type the figures of one who isn't on it. */
    agentId: z.string(),
    agentName: z.string().trim().max(100),
    from: z.string().min(1, "Choose the first day."),
    to: z.string().min(1, "Choose the last day."),
    baseAmount: z.string(),
    percent: z.string(),
  })
  .superRefine((v, ctx) => {
    const fail = (path: string, message: string) => ctx.addIssue({ code: z.ZodIssueCode.custom, path: [path], message });
    if (v.from && v.to && v.from > v.to) fail("to", "The last day must be on or after the first.");
    if (v.payeeType === "SALESMAN") {
      if (!v.salesmanId) fail("salesmanId", "Choose a salesman.");
      return;
    }
    const purchase = v.side === "PURCHASE";
    if (v.agentId && !purchase) return;
    if (!v.agentId && !v.agentName) fail("agentName", "Enter the agent's name.");
    if (!amount.safeParse(v.baseAmount).success || Number(v.baseAmount) <= 0) fail("baseAmount", purchase ? "Enter the purchase amount." : "Enter the sales amount.");
    if (!amount.safeParse(v.percent).success || Number(v.percent) <= 0 || Number(v.percent) > 100) fail("percent", "Enter a percent up to 100.");
  });
export type CommissionValues = z.infer<typeof commissionForm>;
