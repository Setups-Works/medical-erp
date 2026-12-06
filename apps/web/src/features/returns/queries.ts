"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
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
