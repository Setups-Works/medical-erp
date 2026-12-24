"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** Marunthagam's invoices to this business (ADM-10). */
export const useTenantBills = () => useQuery({ queryKey: keys.tenantBills, queryFn: () => api.get("/api/v1/subscription/invoices") });

/** The link that pays an invoice through Marunthagam's gateway; asking again returns the same one. */
export function usePayLink() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (invoiceId: string) => api.post("/api/v1/subscription/invoices/{invoiceId}/payment-link", { params: { invoiceId } }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.tenantBills }),
  });
}

/** Asks the provider now, for when its confirmation is late. */
export function useCheckPayment() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (invoiceId: string) => api.post("/api/v1/subscription/invoices/{invoiceId}/payment-check", { params: { invoiceId } }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.tenantBills }),
  });
}
