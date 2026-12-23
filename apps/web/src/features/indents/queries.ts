"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const INDENT_PAGE_SIZE = 20;

/** Branches the person works at, limits and what they may do (raise, consolidate). */
export const useIndentOptions = () => useQuery({ queryKey: keys.indents.options, queryFn: () => api.get("/api/v1/indents/options"), staleTime: 5 * 60_000 });

export const useIndents = (status: string, branchId: string, q: string, page: number, enabled: boolean) =>
  useQuery({
    queryKey: keys.indents.list(status, branchId, q, page),
    queryFn: () => api.get("/api/v1/indents", { query: { status: status || undefined, branchId: branchId || undefined, q: q || undefined, page, size: INDENT_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });

/** Indent status per outlet (how many of each status). */
export const useOutletStatus = (enabled: boolean) => useQuery({ queryKey: keys.indents.outlets, queryFn: () => api.get("/api/v1/indents/outlet-status"), enabled });

export const useIndent = (id: string) => useQuery({ queryKey: keys.indents.detail(id), queryFn: () => api.get("/api/v1/indents/{id}", { params: { id } }), enabled: Boolean(id) });

/** What the outlet would order from its min / max levels. */
export const useIndentSuggestions = (branchId: string, enabled: boolean) =>
  useQuery({ queryKey: keys.indents.suggestions(branchId), queryFn: () => api.get("/api/v1/indents/suggestions", { query: { branchId: branchId || undefined } }), enabled });

/** Head office's open lines grouped by medicine; with a warehouse it also shows what that branch holds. */
export const useConsolidation = (warehouseBranchId: string, enabled: boolean) =>
  useQuery({ queryKey: keys.indents.consolidation(warehouseBranchId), queryFn: () => api.get("/api/v1/indents/consolidation", { query: { warehouseBranchId: warehouseBranchId || undefined } }), enabled });

type Lines = { itemId: string; qty: string }[];
export type IndentBody = { branchId?: string; neededBy?: string; notes?: string; source: "MANUAL" | "MIN_MAX"; lines: Lines };

const clean = (b: IndentBody) => ({ ...b, branchId: b.branchId || undefined, neededBy: b.neededBy || undefined, notes: b.notes || undefined, lines: b.lines.map((l) => ({ itemId: l.itemId, qty: l.qty })) });

function useRefresh() {
  const qc = useQueryClient();
  return () => qc.invalidateQueries({ queryKey: keys.indents.all });
}

/** Raises an indent; the key (a client UUID) makes a retry return the same indent. */
export function useCreateIndent() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ body, key }: { body: IndentBody; key: string }) => api.post("/api/v1/indents", { body: clean(body), idempotencyKey: key }),
    onSettled: refresh,
  });
}

export function useUpdateIndent(id: string) {
  const refresh = useRefresh();
  return useMutation({ mutationFn: ({ body, version }: { body: IndentBody; version: number }) => api.put("/api/v1/indents/{id}", { params: { id }, body: clean(body), ifMatch: version }), onSettled: refresh });
}

export function useSubmitIndent(id: string) {
  const refresh = useRefresh();
  return useMutation({ mutationFn: (version: number) => api.post("/api/v1/indents/{id}/submit", { params: { id }, ifMatch: version }), onSettled: refresh });
}

export function useCancelIndent(id: string) {
  const refresh = useRefresh();
  return useMutation({ mutationFn: ({ reason, version }: { reason: string; version: number }) => api.post("/api/v1/indents/{id}/cancel", { params: { id }, body: { reason }, ifMatch: version }), onSettled: refresh });
}

export function useDeclineLine() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: ({ lineId, reason }: { lineId: string; reason: string }) => api.post("/api/v1/indents/lines/{lineId}/decline", { params: { lineId }, body: { reason } }), onSettled: refresh });
}

/** Puts open lines on one supplier purchase order. */
export function useOrderLines() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ body, key }: { body: { lineIds: string[]; supplierId: string; deliveryBranchId: string; expectedDate?: string; rates: { itemId: string; rate: string }[] }; key: string }) =>
      api.post("/api/v1/indents/consolidation/purchase-order", { body: { ...body, expectedDate: body.expectedDate || undefined }, idempotencyKey: key }),
    onSettled: refresh,
  });
}

/** Sends lines of one indent from a warehouse branch by stock transfer. */
export function useSendLines() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: (body: { indentId: string; fromBranchId: string; lines: { lineId: string; qty?: string }[]; notes?: string }) => api.post("/api/v1/indents/consolidation/transfer", { body }),
    onSettled: refresh,
  });
}

/** The receiving outlet confirms a transfer in transit. */
export function useReceiveTransfer() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: async (id: string) => {
      const t = await api.get("/api/v1/stock-transfers/{id}", { params: { id } });
      return api.post("/api/v1/stock-transfers/{id}/receive", { params: { id }, ifMatch: t.version });
    },
    onSettled: refresh,
  });
}
