"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { PlatformSubscriptionRequest } from "@marunthagam/api-client";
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

// ---------------------------------------------------------------- analytics and support session (DSH-09, PLT-15)

/** Plans, estimated revenue, usage and health across every business. Refreshed every minute. */
export const usePlatformAnalytics = (enabled: boolean) =>
  useQuery({ queryKey: keys.platform.analytics, queryFn: () => platformApi.get("/api/v1/platform/analytics"), enabled, refetchInterval: 60_000 });

/** Has the owner allowed Marunthagam support to look at this business right now? */
export const useSupportAccess = (tenantId: string, enabled: boolean) =>
  useQuery({
    queryKey: keys.platform.support(tenantId),
    queryFn: () => platformApi.get("/api/v1/platform/customers/{id}/support-access", { params: { id: tenantId } }),
    enabled,
  });

/** Opens a read-only support session; the caller moves the staff member into the business's screens with the token. */
export function useOpenSupportSession(tenantId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: () => platformApi.post("/api/v1/platform/customers/{id}/support-session", { params: { id: tenantId } }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.platform.support(tenantId) }),
  });
}
