"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { PurchaseReturnRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- purchase returns, the history (returns /api/v1/purchase-returns, RET-03)

export const RETURN_PAGE_SIZE = 25;

/** Filters as the screen holds them (all optional; `q` is searched from 2 letters, dates are yyyy-MM-dd). */
export type ReturnFilter = { status?: string; supplierId?: string; reason?: string; q?: string; from?: string; to?: string };

/** One page of purchase returns, newest first. The previous page stays on screen while the next loads. */
export function useReturns(filter: ReturnFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.purchase.returns(filter, page),
    queryFn: () => api.get("/api/v1/purchase-returns", { query: { ...filter, page, size: RETURN_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** One return with its batch-wise lines (the side drawer). Fetched only while a row is open. */
export const useReturn = (id: string | null) =>
  useQuery({ queryKey: keys.purchase.return(id ?? ""), queryFn: () => api.get("/api/v1/purchase-returns/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id) });

/** The reasons and statuses for the filters. */
export const useReturnOptions = (enabled = true) =>
  useQuery({ queryKey: keys.purchase.returnOptions, queryFn: () => api.get("/api/v1/purchase-returns/options"), staleTime: 5 * 60_000, enabled });

/** Saves a draft. `idempotencyKey` is made once per form, so a retry returns the same return, not a second one. */
export function useCreateReturn() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: PurchaseReturnRequest; idempotencyKey: string }) => api.post("/api/v1/purchase-returns", { body, idempotencyKey }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["purchase", "returns"] }),
  });
}

/** Posts a draft under the version seen: the stock leaves and the debit note is raised. */
export function usePostReturn() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, idempotencyKey }: { id: string; version: number; idempotencyKey: string }) => api.post("/api/v1/purchase-returns/{id}/post", { params: { id }, ifMatch: version, idempotencyKey }),
    onSettled: () => Promise.all([["purchase", "returns"], ["inventory"]].map((queryKey) => qc.invalidateQueries({ queryKey }))),
  });
}

/** Cancels a draft under the version the person saw (If-Match). */
export function useCancelReturn() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/purchase-returns/{id}/cancel", { params: { id }, ifMatch: version, body: { reason } }),
    // Settled, not success: a stale-version answer means the list is out of date too.
    onSettled: () => qc.invalidateQueries({ queryKey: ["purchase", "returns"] }),
  });
}
