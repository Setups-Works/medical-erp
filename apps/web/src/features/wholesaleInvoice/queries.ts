"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** The kinds of additional charge and how GST is treated on them (for the invoice form). */
export const useWholesaleOptions = () => useQuery({ queryKey: keys.wholesaleInvoice.options, queryFn: () => api.get("/api/v1/wholesale/invoices/options"), staleTime: 5 * 60_000 });

/** A posted invoice with its dispatch details, charges, combined bill and e-invoice state. */
export const useWholesaleInvoice = (id: string) => useQuery({ queryKey: keys.wholesaleInvoice.detail(id), queryFn: () => api.get("/api/v1/wholesale/invoices/{id}", { params: { id } }), enabled: Boolean(id), retry: false });

export type DispatchBody = { orderNo?: string; orderDate?: string; lrNo?: string; lrDate?: string; transporterName?: string; vehicleNo?: string; cases?: number; weightKg?: string };

export function useSaveDispatch() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: DispatchBody; version?: number }) => api.put("/api/v1/wholesale/invoices/{id}/dispatch", { params: { id }, body, ifMatch: version }),
    onSuccess: (_d, v) => void qc.invalidateQueries({ queryKey: keys.wholesaleInvoice.detail(v.id) }),
  });
}

export function useCancelEInvoice() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, reason, remark }: { id: string; reason: string; remark: string }) => api.post("/api/v1/wholesale/invoices/{id}/einvoice/cancel", { params: { id }, body: { reason, remark } }),
    onSuccess: (_d, v) => void qc.invalidateQueries({ queryKey: keys.wholesaleInvoice.detail(v.id) }),
  });
}

export function useMakeEInvoice() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id }: { id: string }) => api.post("/api/v1/wholesale/invoices/{id}/einvoice", { params: { id } }),
    onSuccess: (_d, v) => void qc.invalidateQueries({ queryKey: keys.wholesaleInvoice.detail(v.id) }),
  });
}
