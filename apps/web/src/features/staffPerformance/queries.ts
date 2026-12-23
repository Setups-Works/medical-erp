"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- staff performance (ANX-08)

export const STAFF_PAGE_SIZE = 25;
export type StaffFilter = { from?: string; to?: string; q?: string };

export const useStaffPerformance = (by: string, filter: StaffFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.staffPerformance.list(by, filter, page), queryFn: () => api.get("/api/v1/reports/staff-performance", { query: { by, ...filter, page, size: STAFF_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });

export const useStaffCounters = (filter: StaffFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.staffPerformance.counters(filter, page), queryFn: () => api.get("/api/v1/reports/staff-performance/counters", { query: { from: filter.from, to: filter.to, page, size: STAFF_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });
