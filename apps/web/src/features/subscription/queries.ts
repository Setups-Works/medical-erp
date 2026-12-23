"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** The business's license and plan (LIC-03); `enabled` false for a person without `subscription.license.view`. */
export function useLicense(enabled = true) {
  return useQuery({ queryKey: keys.license.state, queryFn: () => api.get("/api/v1/license"), enabled });
}

/**
 * Activates a license key. The key lives only in the request: `gcTime: 0` drops the mutation (and its variables) the
 * moment it settles, nothing is written to storage, and the answer never carries the key back.
 */
export function useActivateLicense() {
  const qc = useQueryClient();
  return useMutation({
    gcTime: 0,
    mutationFn: (licenseKey: string) => api.post("/api/v1/license/activate", { body: { licenseKey } }),
    onSuccess: (state) => {
      qc.setQueryData(keys.license.state, state);
    },
    // A "this business already has a license" answer means the page was out of date.
    onError: () => qc.invalidateQueries({ queryKey: keys.license.state }),
  });
}

/** The plan page: current plan, usage, the trial rule and the plans on offer (needs `subscription.plan.view`). */
export function usePlanCatalogue(enabled = true) {
  return useQuery({ queryKey: keys.subscription.plan, queryFn: () => api.get("/api/v1/subscription"), enabled });
}

/**
 * Starts a trial on a plan, or switches plan while on a trial. `version` is the subscription version the page read (If-Match);
 * it is left out the first time. Settled, not success: a stale-version answer means the page is out of date. The onboarding
 * checklist changes too (the Plan step is done).
 */
export function useStartTrial() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ planId, version }: { planId: string; version?: number }) => api.post("/api/v1/subscription/trial", { body: { planId }, ifMatch: version }),
    onSuccess: (catalogue) => qc.setQueryData(keys.subscription.plan, catalogue),
    onSettled: () => {
      void qc.invalidateQueries({ queryKey: keys.subscription.plan });
      void qc.invalidateQueries({ queryKey: keys.onboarding.checklist });
    },
  });
}
