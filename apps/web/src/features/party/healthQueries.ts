"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { CustomerHealthRequest } from "@marunthagam/api-client";
import type { prescriptionAccessPurposes } from "@marunthagam/validation";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

type Purpose = (typeof prescriptionAccessPurposes)[number];

/** Whether health notes exist, without their values (PTY-02). */
export const useHealthStatus = (id: string, enabled: boolean) => useQuery({ queryKey: keys.party.customerHealth(id), queryFn: () => api.get("/api/v1/customers/{customerId}/health", { params: { customerId: id } }), enabled });

/** Reading is a logged action, so it is a mutation: never cached, never refetched on its own. */
export function useViewHealth(id: string) {
  return useMutation({ mutationFn: (purpose: Purpose) => api.post("/api/v1/customers/{customerId}/health/view", { params: { customerId: id }, body: { purpose } }), gcTime: 0 });
}

export function useSaveHealth(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, version }: { body: CustomerHealthRequest; version?: number }) => api.put("/api/v1/customers/{customerId}/health", { params: { customerId: id }, body, ifMatch: version }),
    gcTime: 0,
    onSettled: () => qc.invalidateQueries({ queryKey: keys.party.customerHealth(id) }),
  });
}

/** The customer withdraws consent: the profile is erased (DPDP). */
export function useWithdrawHealthConsent(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: () => api.delete("/api/v1/customers/{customerId}/health", { params: { customerId: id } }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.party.customerHealth(id) }),
  });
}
