"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { SupplierBankRequest } from "@meno/api-client";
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
