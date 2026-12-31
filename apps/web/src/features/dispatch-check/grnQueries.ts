"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { isApiError } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- GRN check-in (purchase /api/v1/grn-checks, WHS-19)

/** The check of a goods received note, or null when nobody has started one (the API answers 404 for that, which is not an error here). */
export function useReceiptCheck(receiptId: string | null) {
  return useQuery({
    queryKey: keys.grnChecks.byReceipt(receiptId ?? ""),
    queryFn: async () => {
      try {
        return await api.get("/api/v1/grn-checks/by-receipt/{receiptId}", { params: { receiptId: receiptId ?? "" } });
      } catch (e) {
        if (isApiError(e) && e.status === 404) return null;
        throw e;
      }
    },
    enabled: Boolean(receiptId),
    // Several checkers scan into the same check: pick up their scans without a reload.
    refetchInterval: 5000,
    retry: false,
  });
}

/** Every change reloads the check, even a refused one: somebody else may have changed it meanwhile. */
function useCheckAction<V, R = unknown>(send: (vars: V) => Promise<R>, receiptId: string) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: send, onSettled: () => qc.invalidateQueries({ queryKey: keys.grnChecks.byReceipt(receiptId) }) });
}

export const useStartReceiptCheck = (receiptId: string) => useCheckAction<void>(() => api.post("/api/v1/grn-checks/by-receipt/{receiptId}", { params: { receiptId } }), receiptId);

export const useReceiptScan = (receiptId: string, checkId: string) =>
  useCheckAction((body: { code: string; batchNo: string; rackCode: string; qty?: string }) => api.post("/api/v1/grn-checks/{id}/scans", { params: { id: checkId }, body }), receiptId);

export const useRemoveReceiptScan = (receiptId: string, checkId: string) =>
  useCheckAction((scanId: string) => api.delete("/api/v1/grn-checks/{id}/scans/{scanId}", { params: { id: checkId, scanId } }), receiptId);

export const useCompleteReceiptCheck = (receiptId: string, checkId: string) =>
  useCheckAction((version: number) => api.post("/api/v1/grn-checks/{id}/complete", { params: { id: checkId }, ifMatch: version }), receiptId);
