import { z } from "zod";

// Clone set-up (PLT-31). The same rules as the API's checks.
export const branchCloneForm = z.object({
  sourceBranchId: z.string().min(1, "Choose the branch to copy from."),
  targetBranchId: z.string().min(1, "Choose the branch to copy to."),
  kinds: z.array(z.string()).min(1, "Choose at least one thing to copy."),
}).refine((v) => v.sourceBranchId !== v.targetBranchId, { path: ["targetBranchId"], message: "Choose a different branch to copy to." });
