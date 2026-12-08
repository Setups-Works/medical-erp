"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- sales returns, the history (returns /api/v1/sales-returns, RET-01, read only)

export const SALES_RETURN_PAGE_SIZE = 25;

/** Filters as the screen holds them (all optional; `q` is searched from 2 letters, dates are yyyy-MM-dd). */
export type SalesReturnFilter = { q?: string; status?: string; reason?: string; from?: string; to?: string };

/** One page of sales returns, newest first, with the figures of the whole filtered set. The previous page stays on screen while the next loads. */
export function useSalesReturns(filter: SalesReturnFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.sales.returns(filter, page),
    queryFn: () => api.get("/api/v1/sales-returns", { query: { ...filter, page, size: SALES_RETURN_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
    retry: false,
  });
}

/** One return with its lines (the side drawer). Fetched only while a row is open. */
export const useSalesReturn = (id: string | null) =>
  useQuery({ queryKey: keys.sales.returnDetail(id ?? ""), queryFn: () => api.get("/api/v1/sales-returns/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id), retry: false });

/** The reasons and statuses for the filters: never hard-coded in the screen. */
export const useSalesReturnOptions = (enabled = true) =>
  useQuery({ queryKey: keys.sales.returnOptions, queryFn: () => api.get("/api/v1/sales-returns/options"), staleTime: 5 * 60_000, enabled });
