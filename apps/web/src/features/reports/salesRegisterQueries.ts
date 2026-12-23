"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** The sales registers and trends (reporting /api/v1/reports/sales, RPT-02, ANX-06, ANX-07). */
export const SALES_REGISTER_PAGE_SIZE = 25;

export type SalesGrouping = "DAY" | "MONTH" | "CUSTOMER" | "DOCTOR" | "USER" | "BRANCH";

/** Filters as the API takes them; undefined means "any". `q` needs 2+ letters. */
export type SalesRegisterFilter = { q?: string; from?: string; to?: string };

export function useSalesGroups(by: SalesGrouping, filter: SalesRegisterFilter, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.reports.salesRegister(by, filter, page),
    queryFn: () => api.get("/api/v1/reports/sales/register", { query: { by, ...filter, page, size: SALES_REGISTER_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
}

export function useSalesBills(filter: SalesRegisterFilter, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.reports.salesRegister("BILLS", filter, page),
    queryFn: () => api.get("/api/v1/reports/sales/bills", { query: { ...filter, page, size: SALES_REGISTER_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
}

export function useSalesShifts(filter: Pick<SalesRegisterFilter, "from" | "to">, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.reports.salesRegister("SHIFTS", filter, page),
    queryFn: () => api.get("/api/v1/reports/sales/shifts", { query: { from: filter.from, to: filter.to, page, size: SALES_REGISTER_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
}

export function useSalesReturns(filter: SalesRegisterFilter, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.reports.salesRegister("RETURNS", filter, page),
    queryFn: () => api.get("/api/v1/reports/sales/returns", { query: { ...filter, page, size: SALES_REGISTER_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
}

export function useSalesTrend(enabled: boolean) {
  return useQuery({
    queryKey: keys.reports.salesRegister("TRENDS", {}, 0),
    queryFn: () => api.get("/api/v1/reports/sales/trends", { query: { months: 12 } }),
    enabled,
  });
}
