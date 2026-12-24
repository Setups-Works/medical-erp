"use client";

import { keepPreviousData, useMutation, useQueries, useQuery, useQueryClient } from "@tanstack/react-query";
import type { ItemDetail, PurchaseEntryRequest, RateContractRequest } from "@marunthagam/api-client";
import { d } from "@marunthagam/billing-engine";
import { triggerBlobDownload } from "@/features/admin/imports/queries";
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
  return () => Promise.all([keys.purchase.all, keys.purchase.entry(id), keys.inventory.all, keys.pos.all].map((queryKey) => qc.invalidateQueries({ queryKey })));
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

/** The medicines on the bill (pack, maker, HSN) and the GST % each HSN carries today, for the live totals. Missing = not known; the server decides on save. */
export function useLineItems(itemIds: readonly string[]) {
  const ids = [...new Set(itemIds)];
  const details = useQueries({ queries: ids.map((id) => ({ queryKey: keys.catalog.detail(id), queryFn: () => api.get("/api/v1/items/{id}", { params: { id } }), staleTime: 60_000 })) });
  const items = new Map<string, ItemDetail>();
  details.forEach((q, i) => q.data && items.set(ids[i] ?? "", q.data));
  const codes = [...new Set([...items.values()].map((i) => i.hsnCode ?? "").filter((h) => /^[0-9]{4}([0-9]{2}){0,2}$/.test(h)))];
  const taxes = useQueries({ queries: codes.map((hsn) => ({ queryKey: keys.catalog.hsnTax(hsn), queryFn: () => api.get("/api/v1/items/hsn-tax", { query: { hsn } }), staleTime: 60_000 })) });
  const gstByHsn = new Map<string, string>();
  taxes.forEach((q, i) => q.data?.mapped && q.data.rate && gstByHsn.set(codes[i] ?? "", d(q.data.rate).toString()));
  return { items, gstOf: (itemId: string) => gstByHsn.get(items.get(itemId)?.hsnCode ?? "") };
}

// ---------------------------------------------------------------- supplier bill attachments (PUR-10, PLT-24)

export const usePurchaseAttachments = (invoiceId: string) =>
  useQuery({ queryKey: keys.purchase.attachments(invoiceId), queryFn: () => api.get("/api/v1/purchase-invoices/{invoiceId}/attachments", { params: { invoiceId } }) });

export function useAddPurchaseAttachment(invoiceId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ file, label }: { file: File; label?: string }) => {
      const formData = new FormData();
      formData.append("file", file);
      return api.post("/api/v1/purchase-invoices/{invoiceId}/attachments", { params: { invoiceId }, query: label ? { label } : undefined, formData });
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.purchase.attachments(invoiceId) }),
  });
}

export function useRemovePurchaseAttachment(invoiceId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (attachmentId: string) => api.delete("/api/v1/purchase-invoices/{invoiceId}/attachments/{attachmentId}", { params: { invoiceId, attachmentId } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.purchase.attachments(invoiceId) }),
  });
}

export function useDownloadPurchaseAttachment(invoiceId: string) {
  return useMutation({
    mutationFn: async ({ attachmentId, name }: { attachmentId: string; name: string }) => {
      const res = await api.download("/api/v1/purchase-invoices/{invoiceId}/attachments/{attachmentId}", { params: { invoiceId, attachmentId } });
      triggerBlobDownload(res.blob, name);
    },
  });
}

// ---------------------------------------------------------------- distributor rate contracts (PTY-14)

export const useRateContracts = (supplierId: string) =>
  useQuery({ queryKey: keys.purchase.contracts(supplierId), queryFn: () => api.get("/api/v1/rate-contracts", { query: { supplierId } }), enabled: supplierId !== "" });

export function useAddRateContract(supplierId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: RateContractRequest) => api.post("/api/v1/rate-contracts", { query: { supplierId }, body }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.purchase.contracts(supplierId) }),
  });
}

export function useRemoveRateContract(supplierId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version }: { id: string; version: number }) => api.delete("/api/v1/rate-contracts/{id}", { params: { id }, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.purchase.contracts(supplierId) }),
  });
}
