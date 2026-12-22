"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- salesman report (WHS-09)

export const SALESMAN_PAGE_SIZE = 25;
export type SalesmanFilter = { from?: string; to?: string; q?: string; activeOnly?: string };

export const useSalesmanReport = (filter: SalesmanFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.salesmanReport.list(filter, page), queryFn: () => api.get("/api/v1/reports/salesmen", { query: { ...filter, page, size: SALESMAN_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });
