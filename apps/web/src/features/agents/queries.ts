"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** The commission report of the Agents page (PTY-28). */
export const COMMISSION_PAGE_SIZE = 25;
export type CommissionFilter = { type: "AGENT" | "SALESMAN"; from?: string; to?: string; q?: string };

export const useCommissionReport = (filter: CommissionFilter, page: number, enabled: boolean) =>
  useQuery({ queryKey: keys.commissionReport(filter, page), queryFn: () => api.get("/api/v1/reports/agent-commission", { query: { ...filter, page, size: COMMISSION_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });
