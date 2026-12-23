import { z } from "zod";

/** A customer or retailer complaint (CRM-02). */
export const complaintForm = z
  .object({
    typeCode: z.string().min(1, "Choose what went wrong."),
    complainant: z.string().trim().min(1, "Enter who is complaining.").max(200),
    billNo: z.string().trim().max(40),
    details: z.string().trim().min(1, "Describe the complaint.").max(1000),
    status: z.enum(["OPEN", "IN_PROGRESS", "RESOLVED"]),
    ownerName: z.string().trim().max(100),
    dueDate: z.string(),
    resolution: z.string().trim().max(1000),
  })
  .superRefine((v, ctx) => {
    if (v.status === "RESOLVED" && !v.resolution) ctx.addIssue({ code: z.ZodIssueCode.custom, path: ["resolution"], message: "Say how it was resolved." });
  });
export type ComplaintValues = z.infer<typeof complaintForm>;
