"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- sales performance (ANX-03, WHS-09)

export const SALES_PERFORMANCE_PAGE_SIZE = 25;
export type SalesPerformanceFilter = { from?: string; to?: string; q?: string; status?: string };

export const useSalesPerformance = (view: string, filter: SalesPerformanceFilter, page: number, enabled = true) =>
  useQuery({
    queryKey: keys.salesPerformance.list(view, filter, page),
    queryFn: () => api.get("/api/v1/reports/sales-performance", { query: { view, ...filter, page, size: SALES_PERFORMANCE_PAGE_SIZE } }),
    // Keep the rows while paging or filtering, never the rows of another view.
    placeholderData: (previous, query) => (query?.queryKey[1] === view ? keepPreviousData(previous) : undefined),
    enabled,
  });
