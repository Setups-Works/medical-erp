"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** Offline bills the server kept aside (SEC-02). */
export const useQuarantinedBills = (enabled: boolean) =>
  useQuery({ queryKey: keys.offlineBills, queryFn: () => api.get("/api/v1/pos/offline-bills", { query: { status: "QUARANTINED" } }), enabled });

export function useResolveOfflineBill() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, resolution }: { id: string; resolution?: string }) =>
      resolution === undefined
        ? api.post("/api/v1/pos/offline-bills/{id}/retry", { params: { id } })
        : api.post("/api/v1/pos/offline-bills/{id}/dismiss", { params: { id }, body: { resolution } }),
    onSettled: () => Promise.all([qc.invalidateQueries({ queryKey: keys.offlineBills }), qc.invalidateQueries({ queryKey: keys.sales.all })]),
  });
}
