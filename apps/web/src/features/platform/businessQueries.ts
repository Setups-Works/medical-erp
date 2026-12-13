"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { PlatformSubscriptionRequest } from "@meno/api-client";
import { platformApi } from "@/lib/platformApi";
import { keys } from "@/lib/query/keys";

export const BUSINESS_PAGE_SIZE = 25;

// ---------------------------------------------------------------- platform dashboard and businesses (PLT-15, DSH-09)

export const usePlatformDashboard = (enabled: boolean) =>
  useQuery({ queryKey: keys.platform.dashboard, queryFn: () => platformApi.get("/api/v1/platform/dashboard"), enabled });

export const useBusinesses = (q: string, status: string, page: number, enabled: boolean) =>
  useQuery({
    queryKey: keys.platform.businesses(q, status, page),
    queryFn: () => platformApi.get("/api/v1/platform/customers", { query: { q: q || undefined, status: status || undefined, page, size: BUSINESS_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });

// ---------------------------------------------------------------- plan, suspend and resume per business (PLT-14, PLT-15)

export const useBusinessSubscription = (tenantId: string, enabled: boolean) =>
  useQuery({
    queryKey: keys.platform.subscription(tenantId),
    queryFn: () => platformApi.get("/api/v1/platform/customers/{tenantId}/subscription", { params: { tenantId } }),
    enabled,
  });

export function useAssignSubscription(tenantId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, version }: { body: PlatformSubscriptionRequest; version?: number }) =>
      platformApi.put("/api/v1/platform/customers/{tenantId}/subscription", { params: { tenantId }, body, ifMatch: version }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.platform.subscription(tenantId) }),
  });
}

/** Suspend or resume; the list and the totals change, so both reload. */
export function useSetBusinessStatus(tenantId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ action, reason }: { action: "suspend" | "resume"; reason: string }) =>
      action === "suspend"
        ? platformApi.post("/api/v1/platform/customers/{id}/suspend", { params: { id: tenantId }, body: { reason } })
        : platformApi.post("/api/v1/platform/customers/{id}/resume", { params: { id: tenantId }, body: { reason } }),
    onSettled: () => {
      void qc.invalidateQueries({ queryKey: ["platform", "businesses"] });
      void qc.invalidateQueries({ queryKey: keys.platform.dashboard });
    },
  });
}
