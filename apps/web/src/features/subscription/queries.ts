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
