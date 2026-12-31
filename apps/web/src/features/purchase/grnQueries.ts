"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { GoodsReceiptRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- goods received notes (purchase /api/v1/goods-receipts, PUR-03)

export const GRN_PAGE_SIZE = 25;

/** Filters as the screen holds them (all optional; `q` is searched from 2 letters, dates are yyyy-MM-dd). */
export type GrnFilter = { status?: string; supplierId?: string; branchId?: string; q?: string; from?: string; to?: string };

/** One page of goods received notes, newest first. The previous page stays on screen while the next loads. */
export function useGoodsReceipts(filter: GrnFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.goodsReceipts.list(filter, page),
    queryFn: () => api.get("/api/v1/goods-receipts", { query: { ...filter, page, size: GRN_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** One note with its lines (the side drawer). Fetched only while a row is open. */
export const useGoodsReceipt = (id: string | null) =>
  useQuery({ queryKey: keys.goodsReceipts.one(id ?? ""), queryFn: () => api.get("/api/v1/goods-receipts/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id) });

/** Branches the person may receive at, the limits and the statuses (needs purchase.grn.manage). */
export const useGrnOptions = (enabled = true) =>
  useQuery({ queryKey: keys.goodsReceipts.options, queryFn: () => api.get("/api/v1/goods-receipts/options"), staleTime: 5 * 60_000, enabled });

/**
 * Records a goods received note. Never optimistic: it takes a number from the branch's series. `idempotencyKey` is
 * generated once per form so a retry after a dropped connection returns the same note, not a second one.
 */
export function useCreateGoodsReceipt() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: GoodsReceiptRequest; idempotencyKey: string }) => api.post("/api/v1/goods-receipts", { body, idempotencyKey }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.goodsReceipts.all }),
  });
}

/** Changes a draft note under the version the person saw (If-Match). Number, date, branch and linked orders stay. */
export function useUpdateGoodsReceipt() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, body }: { id: string; version: number; body: GoodsReceiptRequest }) => api.put("/api/v1/goods-receipts/{id}", { params: { id }, ifMatch: version, body }),
    // Settled, not success: a stale-version answer means the list is out of date too.
    onSettled: () => qc.invalidateQueries({ queryKey: keys.goodsReceipts.all }),
  });
}

/** DRAFT to CANCELLED with a reason, under the version the person saw (If-Match). */
export function useCancelGoodsReceipt() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/goods-receipts/{id}/cancel", { params: { id }, body: { reason }, ifMatch: version }),
    // Settled, not success: a stale-version answer means the list is out of date too.
    onSettled: () => qc.invalidateQueries({ queryKey: keys.goodsReceipts.all }),
  });
}
