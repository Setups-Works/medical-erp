"use client";

import { usePermissions } from "@/hooks/usePermissions";
import { useStoredBranch } from "@/stores/activeBranch";
import { useBranches } from "./queries";

/**
 * The branches the person can pick from, and the picked one. A stored id that is not in this business's list (another
 * account on the same computer, a removed branch) counts as "All branches".
 */
export function useActiveBranch() {
  const canView = usePermissions().has("tenancy.branch.view");
  const branches = useBranches(undefined, 0, canView);
  const items = branches.data?.items ?? [];
  const stored = useStoredBranch();
  const branch = items.find((b) => b.id === stored);
  return { canView, items, branch };
}
