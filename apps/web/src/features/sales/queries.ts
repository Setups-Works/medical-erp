"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** The five headline tiles of the Retail dashboard (DSH-02). Needs sales.dashboard.view; the API checks it. */
export const useRetailDashboard = () => useQuery({ queryKey: keys.sales.dashboard, queryFn: () => api.get("/api/v1/dashboard/retail") });
