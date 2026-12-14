"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { PurchaseEntryRequest } from "@meno/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- purchase invoice entry (PUR-02, PUR-07, PUR-08)

export const usePurchaseInvoice = (id: string) => useQuery({ queryKey: keys.purchase.entry(id), queryFn: () => api.get("/api/v1/purchase-invoices/{id}", { params: { id } }), enabled: id !== "" });

export function useCreatePurchaseInvoice() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: PurchaseEntryRequest; idempotencyKey: string }) => api.post("/api/v1/purchase-invoices", { body, idempotencyKey }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.purchase.all }),
  });
}

/** Post or reverse under the version the person saw; the lists and stock change with it. */
function useInvoiceAction(id: string) {
  const qc = useQueryClient();
  return () => Promise.all([qc.invalidateQueries({ queryKey: keys.purchase.all }), qc.invalidateQueries({ queryKey: keys.purchase.entry(id) })]);
}

export function usePostPurchaseInvoice(id: string) {
  const done = useInvoiceAction(id);
  return useMutation({ mutationFn: (version: number) => api.post("/api/v1/purchase-invoices/{id}/post", { params: { id }, ifMatch: version }), onSettled: done });
}

export function useReversePurchaseInvoice(id: string) {
  const done = useInvoiceAction(id);
  return useMutation({
    mutationFn: ({ version, reason }: { version: number; reason: string }) => api.post("/api/v1/purchase-invoices/{id}/reverse", { params: { id }, body: { reason }, ifMatch: version }),
    onSettled: done,
  });
}

/** Active medicines by name, composition, code or barcode, for adding a line. */
export const useMedicineSearch = (q: string | undefined) =>
  useQuery({ queryKey: keys.purchase.medicineSearch(q ?? ""), queryFn: () => api.get("/api/v1/items/search", { query: { q: q ?? "", limit: 10 } }), enabled: Boolean(q), placeholderData: keepPreviousData });
