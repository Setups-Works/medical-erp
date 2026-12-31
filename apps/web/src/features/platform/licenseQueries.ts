"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { IssueLicenseRequest } from "@marunthagam/api-client";
import { platformApi } from "@/lib/platformApi";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- license console (LIC-02, LIC-08)

export type LicenseStatus = "ISSUED" | "SCHEDULED" | "ACTIVE" | "SUSPENDED" | "REVOKED";
export type LicenseFilter = { status?: LicenseStatus; planId?: string; expiringBefore?: string; q?: string };

export const useLicenses = (filter: LicenseFilter, page: number, enabled: boolean) =>
  useQuery({ queryKey: keys.platform.licenses(filter, page), queryFn: () => platformApi.get("/api/v1/platform/licenses", { query: { ...filter, page, size: 25 } }), placeholderData: keepPreviousData, enabled });

export const useLicense = (id: string) => useQuery({ queryKey: keys.platform.license(id), queryFn: () => platformApi.get("/api/v1/platform/licenses/{id}", { params: { id } }) });

function useRefresh() {
  const qc = useQueryClient();
  return () => Promise.all([qc.invalidateQueries({ queryKey: keys.platform.licensesAll }), qc.invalidateQueries({ queryKey: keys.platform.licenseAll })]);
}

export function useIssueLicense() {
  const done = useRefresh();
  return useMutation({ mutationFn: ({ body, key }: { body: IssueLicenseRequest; key: string }) => platformApi.post("/api/v1/platform/licenses", { body, idempotencyKey: key }), onSettled: done });
}

export type LicenseAction =
  | { action: "extend"; expiresAt: string; reason: string }
  | { action: "change-plan"; planId: string; reason: string }
  | { action: "transfer"; tenantId: string; reason: string }
  | { action: "suspend" | "resume" | "revoke" | "reissue-key"; reason: string };

/** Runs one reason-required change; resolves with the new key when the change made one. */
export function useLicenseAction(id: string, version: number) {
  const done = useRefresh();
  return useMutation({
    mutationFn: async (a: LicenseAction): Promise<string | null> => {
      const opts = { params: { id }, ifMatch: version };
      switch (a.action) {
        case "extend":
          await platformApi.post("/api/v1/platform/licenses/{id}/extend", { ...opts, body: { expiresAt: a.expiresAt, reason: a.reason } });
          return null;
        case "change-plan":
          await platformApi.post("/api/v1/platform/licenses/{id}/change-plan", { ...opts, body: { planId: a.planId, reason: a.reason } });
          return null;
        case "transfer":
          await platformApi.post("/api/v1/platform/licenses/{id}/transfer", { ...opts, body: { tenantId: a.tenantId, reason: a.reason } });
          return null;
        case "suspend":
          await platformApi.post("/api/v1/platform/licenses/{id}/suspend", { ...opts, body: { reason: a.reason } });
          return null;
        case "resume":
          await platformApi.post("/api/v1/platform/licenses/{id}/resume", { ...opts, body: { reason: a.reason } });
          return null;
        case "revoke":
          await platformApi.post("/api/v1/platform/licenses/{id}/revoke", { ...opts, body: { reason: a.reason } });
          return null;
        case "reissue-key": {
          const issued = await platformApi.post("/api/v1/platform/licenses/{id}/reissue-key", { ...opts, body: { reason: a.reason } });
          return issued.key ?? null;
        }
      }
    },
    onSettled: done,
  });
}
