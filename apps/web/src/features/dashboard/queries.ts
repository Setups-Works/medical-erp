"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** The Financial dashboard (DSH-05). Needs finance.reports.view; the API checks it. */
export const useFinanceDashboard = () => useQuery({ queryKey: keys.financeDashboard, queryFn: () => api.get("/api/v1/dashboard/finance") });
