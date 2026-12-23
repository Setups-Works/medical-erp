"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const APPROVAL_PAGE_SIZE = 25;

/** Approval types, the rules and what the person may do (decide, change rules). */
export const useApprovalOptions = () => useQuery({ queryKey: keys.approvals.options, queryFn: () => api.get("/api/v1/approvals/options"), staleTime: 60_000 });

/** `pollMs` reads the list again on a timer; `background` also while the tab is hidden (the phone overview's alerts). */
export const useApprovals = (type: string, status: string, q: string, page: number, enabled: boolean, pollMs?: number, background = false) =>
  useQuery({
    queryKey: keys.approvals.list(type, status, q, page),
    queryFn: () => api.get("/api/v1/approvals", { query: { type: type || undefined, status: status || undefined, q: q || undefined, page, size: APPROVAL_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
    refetchInterval: pollMs ?? false,
    refetchIntervalInBackground: background,
  });

export const useApproval = (id: string) => useQuery({ queryKey: keys.approvals.detail(id), queryFn: () => api.get("/api/v1/approvals/{id}", { params: { id } }), enabled: Boolean(id) });

function useRefresh() {
  const qc = useQueryClient();
  return () => qc.invalidateQueries({ queryKey: keys.approvals.all });
}

type Decision = { id: string; version: number; note: string };

export function useApprove() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: ({ id, version, note }: Decision) => api.post("/api/v1/approvals/{id}/approve", { params: { id }, body: { note }, ifMatch: version }), onSettled: refresh });
}

export function useRejectApproval() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: ({ id, version, note }: Decision) => api.post("/api/v1/approvals/{id}/reject", { params: { id }, body: { note }, ifMatch: version }), onSettled: refresh });
}

export function useCancelApproval() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: ({ id, version, note }: Decision) => api.post("/api/v1/approvals/{id}/cancel", { params: { id }, body: { note }, ifMatch: version }), onSettled: refresh });
}

/** Saves one rule; `version` is the one options reported (0 while none exists). */
export function useSetApprovalRule() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ type, version, body }: { type: string; version: number; body: { enabled: boolean; threshold: string; allowSelfApproval: boolean } }) =>
      api.put("/api/v1/approvals/rules/{type}", { params: { type }, body, ifMatch: version }),
    onSettled: refresh,
  });
}
