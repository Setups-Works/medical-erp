import { useQuery } from "@tanstack/react-query";
import { api } from "@/api/client";
import { queryClient } from "@/api/queryClient";
import { ALL_BRANCHES, session, useSession } from "@/api/session";
import { useAccess } from "./queries";

/** One page is enough: the server's largest. */
const MOST = 200;

/**
 * The branches this person can pick from, and the picked one. As on the web: without the permission to see branches there is nothing to
 * pick, and the server uses the person's own.
 */
export function useBranches() {
  const { has } = useAccess();
  const { branch: stored } = useSession();
  const list = useQuery({
    queryKey: ["branches"],
    queryFn: ({ signal }) => api.get("/api/v1/branches", { query: { size: MOST }, signal }),
    enabled: has("tenancy.branch.view"),
    staleTime: 5 * 60_000,
  });
  const branches = (list.data?.items ?? []).filter((b) => b.active !== false);
  const branch = branches.length === 1 ? branches[0] : branches.find((b) => b.id === stored);
  return {
    branches,
    branch,
    /** More than one, so there is something to choose. */
    canChoose: branches.length > 1,
    /** Nothing usable chosen yet: first sign-in on this phone, or that branch was switched off. */
    mustChoose: branches.length > 1 && !branch && stored !== ALL_BRANCHES,
  };
}

/** Everything on screen may belong to the branch before, so it is asked for again. */
export function chooseBranch(id: string) {
  session.setBranch(id);
  void queryClient.invalidateQueries();
}
