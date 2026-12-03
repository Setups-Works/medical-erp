"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** The four headline tiles of the Purchase dashboard (PUR-12). Needs purchase.dashboard.view; the API checks it. */
export const usePurchaseDashboard = () =>
  useQuery({ queryKey: keys.purchase.dashboard, queryFn: () => api.get("/api/v1/dashboard/purchase") });
