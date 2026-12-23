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

/**
 * The home dashboard (RPT-01, DSH-01, DSH-08, ANX-05): the widgets this person may see, where they land and the highlights.
 * Open to everyone signed in; the API leaves out what the person's permissions don't allow. Refreshed every minute.
 */
export const useHomeDashboard = () => useQuery({ queryKey: keys.homeDashboard, queryFn: () => api.get("/api/v1/dashboard/home"), refetchInterval: 60_000 });

/** The home figures for one period and branch (no branch = every branch the person may use). The last answer stays while the next loads. */
export const useHomeOverview = (branchId: string | undefined, period: string) =>
  useQuery({
    queryKey: keys.homeOverview(branchId ?? "", period),
    queryFn: () => api.get("/api/v1/dashboard/home/overview", { query: { branchId, period } }),
    placeholderData: keepPreviousData,
    refetchInterval: 60_000,
  });
