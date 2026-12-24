"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { isApiError, type DispatchCheckScanResult } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- dispatch checking (sales /api/v1/dispatch-checks, WHS-19)

/** The check of a challan, or null when nobody has started one (the API answers 404 for that, which is not an error here). */
export function useChallanCheck(challanId: string | null) {
  return useQuery({
    queryKey: keys.dispatchChecks.byChallan(challanId ?? ""),
    queryFn: async () => {
      try {
        return await api.get("/api/v1/dispatch-checks/by-challan/{challanId}", { params: { challanId: challanId ?? "" } });
      } catch (e) {
        if (isApiError(e) && e.status === 404) return null;
        throw e;
      }
    },
    enabled: Boolean(challanId),
    // Several checkers scan into the same check: pick up their scans without a reload.
    refetchInterval: 5000,
    retry: false,
  });
}

/** Every change reloads the check, even a refused one: somebody else may have changed it meanwhile. */
function useCheckAction<V, R = unknown>(send: (vars: V) => Promise<R>, challanId: string) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: send, onSettled: () => qc.invalidateQueries({ queryKey: keys.dispatchChecks.byChallan(challanId) }) });
}

export const useStartCheck = (challanId: string) => useCheckAction<void>(() => api.post("/api/v1/dispatch-checks/by-challan/{challanId}", { params: { challanId } }), challanId);

export const useScan = (challanId: string, checkId: string) =>
  useCheckAction<{ code: string; batchNo: string; qty?: string }, DispatchCheckScanResult>((body) => api.post("/api/v1/dispatch-checks/{id}/scans", { params: { id: checkId }, body }), challanId);

export const useRemoveScan = (challanId: string, checkId: string) =>
  useCheckAction<string>((scanId) => api.delete("/api/v1/dispatch-checks/{id}/scans/{scanId}", { params: { id: checkId, scanId } }), challanId);

export const useCompleteCheck = (challanId: string, checkId: string) =>
  useCheckAction<number>((version) => api.post("/api/v1/dispatch-checks/{id}/complete", { params: { id: checkId }, ifMatch: version }), challanId);
