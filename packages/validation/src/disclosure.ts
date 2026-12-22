/**
 * Hall of fame for responsible disclosure (SEC-16, /platform/security). Mirrors DisclosureController's request record,
 * DisclosureCreditService's rules and the ck_disclosure_credit_* constraints: same limits, same words.
 */
import { z } from "zod";

export const CREDIT_LINK_PATTERN = /^https:\/\/\S{3,190}$/;

export const disclosureCredit = z
  .object({
    reporterName: z.string().trim().min(2, "Use 2 to 80 characters.").max(80, "Use 2 to 80 characters."),
    reporterLink: z.string().trim().max(200, "Keep the link under 200 characters.").refine((v) => v === "" || CREDIT_LINK_PATTERN.test(v), "Use a link that starts with https://."),
    title: z.string().trim().min(3, "Use 3 to 160 characters.").max(160, "Use 3 to 160 characters."),
    severity: z.string().min(1, "Choose a severity."),
    reportedOn: z.string().min(1, "Enter the day it was reported."),
    fixedOn: z.string(),
    published: z.boolean(),
  })
  .superRefine((v, ctx) => {
    if (v.fixedOn && v.reportedOn && v.fixedOn < v.reportedOn) ctx.addIssue({ code: "custom", path: ["fixedOn"], message: "It can't be fixed before it was reported." });
    if (v.published && !v.fixedOn) ctx.addIssue({ code: "custom", path: ["fixedOn"], message: "Only a fixed issue can be credited. Enter the day it was fixed." });
  });
export type DisclosureCreditForm = z.input<typeof disclosureCredit>;
export type DisclosureCreditValues = z.infer<typeof disclosureCredit>;
