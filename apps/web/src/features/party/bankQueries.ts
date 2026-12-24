"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { SupplierBankRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** A supplier's bank account (PTY-01). Only the last four digits of the number ever come back. */
export const useSupplierBank = (id: string) => useQuery({ queryKey: keys.party.supplierBank(id), queryFn: () => api.get("/api/v1/suppliers/{supplierId}/bank-account", { params: { supplierId: id } }) });

/** `version` is the account being replaced; leave it out when there is none yet. */
export function useSaveSupplierBank(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, version }: { body: SupplierBankRequest; version?: number }) => api.put("/api/v1/suppliers/{supplierId}/bank-account", { params: { supplierId: id }, body, ifMatch: version }),
    // The typed number must not linger in the mutation cache.
    gcTime: 0,
    onSettled: () => qc.invalidateQueries({ queryKey: keys.party.supplierBank(id) }),
  });
}

/** A second person decides a waiting change (PTY-20). The maker can only withdraw. */
export function useDecideBankChange(id: string) {
  const qc = useQueryClient();
  const done = () => qc.invalidateQueries({ queryKey: keys.party.supplierBank(id) });
  return {
    approve: useMutation({ mutationFn: (changeId: string) => api.post("/api/v1/suppliers/{supplierId}/bank-account/changes/{changeId}/approve", { params: { supplierId: id, changeId } }), onSettled: done }),
    reject: useMutation({ mutationFn: ({ changeId, note }: { changeId: string; note?: string }) => api.post("/api/v1/suppliers/{supplierId}/bank-account/changes/{changeId}/reject", { params: { supplierId: id, changeId }, body: { note } }), onSettled: done }),
    withdraw: useMutation({ mutationFn: (changeId: string) => api.post("/api/v1/suppliers/{supplierId}/bank-account/changes/{changeId}/withdraw", { params: { supplierId: id, changeId } }), onSettled: done }),
  };
}

/** Several accounts (PTY-20): an extra account, removing one, and choosing which one payments use. */
export function useBankAccounts(id: string) {
  const qc = useQueryClient();
  const done = () => qc.invalidateQueries({ queryKey: keys.party.supplierBank(id) });
  return {
    add: useMutation({ mutationFn: (body: SupplierBankRequest) => api.post("/api/v1/suppliers/{supplierId}/bank-account/accounts", { params: { supplierId: id }, body }), gcTime: 0, onSettled: done }),
    remove: useMutation({ mutationFn: (accountId: string) => api.delete("/api/v1/suppliers/{supplierId}/bank-account/accounts/{accountId}", { params: { supplierId: id, accountId } }), onSettled: done }),
    makeMain: useMutation({ mutationFn: (accountId: string) => api.post("/api/v1/suppliers/{supplierId}/bank-account/accounts/{accountId}/make-primary", { params: { supplierId: id, accountId } }), onSettled: done }),
  };
}
