"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const useRoutePlans = () => useQuery({ queryKey: keys.wholesalePlanning("routes"), queryFn: () => api.get("/api/v1/wholesale-planning/routes") });
export const useDeliveryPlan = () => useQuery({ queryKey: keys.wholesalePlanning("trips"), queryFn: () => api.get("/api/v1/wholesale-planning/trips") });
export const useSchemeClaims = (from: string, to: string) =>
  useQuery({ queryKey: keys.wholesalePlanning(`claims-${from}-${to}`), queryFn: () => api.get("/api/v1/wholesale-planning/scheme-claims", { query: { from, to } }), enabled: from !== "" && to !== "" && from <= to });

export function useRefresh() {
  const client = useQueryClient();
  return async <T,>(write: Promise<T>) => {
    const result = await write;
    await client.invalidateQueries({ queryKey: keys.wholesalePlanning() });
    return result;
  };
}
