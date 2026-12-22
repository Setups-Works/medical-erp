"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/**
 * The health of the business (PLT-40): device sync, failed jobs, queues, licence and backups. `enabled` false for a person
 * without `tenancy.health.view`. Read only; the page refreshes itself every minute and whenever the window is focused.
 */
export function useTenantHealth(enabled = true) {
  return useQuery({
    queryKey: keys.health.report,
    queryFn: () => api.get("/api/v1/admin/health"),
    enabled,
    refetchInterval: 60_000,
  });
}
