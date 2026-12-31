"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { CustomerSalesSetupRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** A wholesale customer's price level, route and salesman (PTY-03). */
export const useSalesSetup = (id: string) => useQuery({ queryKey: keys.party.salesSetup(id), queryFn: () => api.get("/api/v1/customers/{customerId}/sales-setup", { params: { customerId: id } }) });

export function useSaveSalesSetup(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, version }: { body: CustomerSalesSetupRequest; version?: number }) => api.put("/api/v1/customers/{customerId}/sales-setup", { params: { customerId: id }, body, ifMatch: version }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.party.salesSetup(id) }),
  });
}
