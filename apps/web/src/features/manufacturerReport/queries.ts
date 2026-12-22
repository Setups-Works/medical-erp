"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- manufacturer-wise reports (RPT-20)

export const MANUFACTURER_PAGE_SIZE = 25;
export type ManufacturerFilter = { from?: string; to?: string; q?: string };

export const useManufacturerReport = (filter: ManufacturerFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.manufacturerReport.list(filter, page), queryFn: () => api.get("/api/v1/reports/manufacturers", { query: { ...filter, page, size: MANUFACTURER_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });
