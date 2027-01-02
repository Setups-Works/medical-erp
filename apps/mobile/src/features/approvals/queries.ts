import type { ApprovalDetail } from "@marunthagam/api-client";
import { isoDateInZone } from "@marunthagam/ui/format";
import { useInfiniteQuery, useMutation, useQuery } from "@tanstack/react-query";
import { useAccess } from "@/access/queries";
import { api } from "@/api/client";
import { queryClient } from "@/api/queryClient";
import { documentOf } from "./documents";
import { ZONE } from "./words";

const KEY = ["approvals"];
const PAGE = 25;
/** As on Home: somebody may ask while the screen is open. */
const EVERY_MINUTE = 60_000;

export type Status = "PENDING" | "APPROVED" | "REJECTED";

/** Not kept on the phone: a decision is taken on what is true now. Who may not decide gets only what they asked for themselves. */
export const useApprovals = (status: Status) =>
  useInfiniteQuery({
    queryKey: [...KEY, "list", status],
    queryFn: ({ pageParam, signal }) => api.get("/api/v1/approvals", { query: { status, page: pageParam, size: PAGE }, signal }),
    initialPageParam: 0,
    getNextPageParam: (last) => ((last.page ?? 0) + 1 < (last.totalPages ?? 0) ? (last.page ?? 0) + 1 : undefined),
    staleTime: 0,
    refetchInterval: EVERY_MINUTE,
  });

export function useDecidedToday() {
  const today = isoDateInZone(ZONE);
  return useQuery({
    queryKey: [...KEY, "decided", today],
    queryFn: ({ signal }) => api.get("/api/v1/approvals", { query: { decidedOn: today, size: PAGE }, signal }),
    // A server older than the app does not know `decidedOn` and would answer with everything.
    select: (page) => (page.items ?? []).filter((a) => a.decidedAt && isoDateInZone(ZONE, new Date(a.decidedAt)) === today),
    staleTime: 0,
  });
}

export const useApproval = (id: string) => useQuery({ queryKey: [...KEY, "one", id], queryFn: ({ signal }) => api.get("/api/v1/approvals/{id}", { params: { id }, signal }), staleTime: 0 });

/** What the request is about. `state` says why there is nothing to show. */
export function useDocument(request: ApprovalDetail | undefined) {
  const { has } = useAccess();
  const kind = request && documentOf(request);
  const allowed = !!kind && kind.permissions.some(has);
  const document = useQuery({ queryKey: [...KEY, "document", request?.type, kind?.id], queryFn: ({ signal }) => kind!.ask(kind!.id, signal), enabled: allowed });
  return { ...document, state: !kind ? "none" : allowed ? "asked" : "denied" } as const;
}

type Decision = { request: ApprovalDetail; note: string };
export type Answer = "approve" | "reject" | "cancel";

/** The version says which request was read, so an answer counts once, and never for something that changed meanwhile. */
export const useAnswer = (answer: Answer) =>
  useMutation({
    mutationFn: ({ request, note }: Decision) => {
      const options = { params: { id: request.id ?? "" }, body: { note }, ifMatch: request.version ?? 0, idempotencyKey: `${answer}-${request.id}-${request.version ?? 0}` };
      if (answer === "approve") return api.post("/api/v1/approvals/{id}/approve", options);
      if (answer === "reject") return api.post("/api/v1/approvals/{id}/reject", options);
      return api.post("/api/v1/approvals/{id}/cancel", options);
    },
    // Also after a refusal: then somebody else was first, and the screen has to say so.
    onSettled: () => Promise.all([queryClient.invalidateQueries({ queryKey: KEY }), queryClient.invalidateQueries({ queryKey: ["home", "homeApprovals"] })]),
  });
