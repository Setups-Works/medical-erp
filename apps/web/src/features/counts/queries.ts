"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const COUNT_PAGE_SIZE = 25;

export const useCountOptions = () => useQuery({ queryKey: keys.counts.options, queryFn: () => api.get("/api/v1/stock-counts/options"), staleTime: 5 * 60_000 });

export const useCounts = (status: string, branch: string, page: number, enabled: boolean) =>
  useQuery({
    queryKey: keys.counts.list(status, branch, page),
    queryFn: () => api.get("/api/v1/stock-counts", { query: { status: status || undefined, branchId: branch || undefined, page, size: COUNT_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });

export const useCount = (id: string) => useQuery({ queryKey: keys.counts.detail(id), queryFn: () => api.get("/api/v1/stock-counts/{id}", { params: { id } }), enabled: Boolean(id) });

/** Posting changes stock, so everything in inventory reloads too. */
function useReload() {
  const qc = useQueryClient();
  return () => {
    void qc.invalidateQueries({ queryKey: keys.counts.all });
    void qc.invalidateQueries({ queryKey: ["inventory"] });
  };
}

export function useStartCount() {
  const reload = useReload();
  return useMutation({ mutationFn: ({ body, key }: { body: { branchId: string; scope: "ALL" | "ITEMS"; itemIds?: string[]; notes?: string }; key: string }) => api.post("/api/v1/stock-counts", { body, idempotencyKey: key }), onSuccess: reload });
}

export function useEnterCounts() {
  const reload = useReload();
  return useMutation({ mutationFn: ({ id, version, entries }: { id: string; version: number; entries: { lineId: string; countedQty: string }[] }) => api.put("/api/v1/stock-counts/{id}/entries", { params: { id }, body: { entries }, ifMatch: version }), onSuccess: reload });
}

export function usePostCount() {
  const reload = useReload();
  return useMutation({ mutationFn: ({ id, version }: { id: string; version: number }) => api.post("/api/v1/stock-counts/{id}/post", { params: { id }, ifMatch: version }), onSettled: reload });
}

export function useCancelCount() {
  const reload = useReload();
  return useMutation({ mutationFn: ({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/stock-counts/{id}/cancel", { params: { id }, body: { reason }, ifMatch: version }), onSettled: reload });
}
