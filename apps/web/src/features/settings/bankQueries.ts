"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { isApiError, type BankAccountUpdateRequest, type NewBankAccountRequest } from "@meno/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- the business's bank accounts (payment, ADM-02)

export const useBankAccounts = (enabled: boolean) => useQuery({ queryKey: keys.bankAccounts, queryFn: () => api.get("/api/v1/bank-accounts", { query: { size: 200 } }), enabled });

/** Bank and branch for a complete IFSC; null when the directory doesn't know it (the person then types them). */
export function useIfsc(ifsc: string, enabled: boolean) {
  return useQuery({
    queryKey: keys.ifsc(ifsc),
    queryFn: async () => {
      try {
        return await api.get("/api/v1/reference/ifsc/{ifsc}", { params: { ifsc } });
      } catch (e) {
        if (isApiError(e) && e.status === 404) return null;
        throw e;
      }
    },
    enabled,
    staleTime: 5 * 60_000,
  });
}

export function useCreateBankAccount() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: NewBankAccountRequest) => api.post("/api/v1/bank-accounts", { body }),
    // The typed number must not linger in the mutation cache.
    gcTime: 0,
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.bankAccounts }),
  });
}

export function useUpdateBankAccount() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: BankAccountUpdateRequest; version: number }) => api.put("/api/v1/bank-accounts/{id}", { params: { id }, body, ifMatch: version }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.bankAccounts }),
  });
}
