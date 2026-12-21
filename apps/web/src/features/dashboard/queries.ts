"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** The Financial dashboard (DSH-05). Needs finance.reports.view; the API checks it. */
export const useFinanceDashboard = () => useQuery({ queryKey: keys.financeDashboard, queryFn: () => api.get("/api/v1/dashboard/finance") });

/** The Branch dashboard (DSH-06, RPT-10, MKT-10). No dates = this month. The last answer stays while the next loads. */
export const useBranchDashboard = (from: string, to: string) =>
  useQuery({
    queryKey: keys.branchDashboard(from, to),
    queryFn: () => api.get("/api/v1/dashboard/branches", { query: { from: from || undefined, to: to || undefined } }),
    placeholderData: keepPreviousData,
  });
