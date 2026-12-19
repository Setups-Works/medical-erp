"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** Counter preferences for the POS screen; sales.invoice.view is sufficient for this read-only list. */
export function usePosCounters(enabled: boolean) {
  return useQuery({
    queryKey: [...keys.devices.counters, "pos"],
    queryFn: () => api.get("/api/v1/sync/counters", { query: { active: true, page: 0, size: 200 } }),
    enabled,
    retry: false,
  });
}
