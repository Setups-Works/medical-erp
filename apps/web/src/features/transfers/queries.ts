"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const TRANSFER_PAGE_SIZE = 25;

export const useTransferOptions = () => useQuery({ queryKey: keys.transfers.options, queryFn: () => api.get("/api/v1/stock-transfers/options"), staleTime: 5 * 60_000 });

export const useTransfers = (status: string, from: string, to: string, page: number, enabled: boolean) =>
  useQuery({
    queryKey: keys.transfers.list(status, from, to, page),
    queryFn: () => api.get("/api/v1/stock-transfers", { query: { status: status || undefined, fromBranchId: from || undefined, toBranchId: to || undefined, page, size: TRANSFER_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });

export const useTransfer = (id: string) => useQuery({ queryKey: keys.transfers.detail(id), queryFn: () => api.get("/api/v1/stock-transfers/{id}", { params: { id } }), enabled: Boolean(id) });

function useRefresh() {
  const qc = useQueryClient();
  return () => {
    void qc.invalidateQueries({ queryKey: keys.transfers.all });
    void qc.invalidateQueries({ queryKey: keys.indents.all });
  };
}

export function useCreateTransfer() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: (body: { fromBranchId: string; toBranchId: string; notes?: string; lines: { itemId: string; qty: string }[] }) => api.post("/api/v1/stock-transfers", { body }), onSuccess: refresh });
}

export function useReceiveTransfer() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: ({ id, version }: { id: string; version: number }) => api.post("/api/v1/stock-transfers/{id}/receive", { params: { id }, ifMatch: version }), onSettled: refresh });
}

export function useCancelTransfer() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: ({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/stock-transfers/{id}/cancel", { params: { id }, body: { reason }, ifMatch: version }), onSettled: refresh });
}

/** The tax invoice of a transfer between two GSTINs: the live one, else the last cancelled. */
export const useTransferInvoice = (id: string) =>
  useQuery({ queryKey: keys.transfers.invoice(id), queryFn: () => api.get("/api/v1/stock-transfers/{id}/tax-invoice", { params: { id } }), enabled: Boolean(id), retry: false });

/** Making it posts to the books and the GST returns of both registrations, so those reload too. */
function useRefreshInvoice() {
  const refresh = useRefresh();
  const qc = useQueryClient();
  return () => {
    refresh();
    void qc.invalidateQueries({ queryKey: ["gst"] });
    void qc.invalidateQueries({ queryKey: ["accounting"] });
  };
}

export function useMakeTransferInvoice() {
  const refresh = useRefreshInvoice();
  return useMutation({ mutationFn: (id: string) => api.post("/api/v1/stock-transfers/{id}/tax-invoice", { params: { id } }), onSettled: refresh });
}

export function useCancelTransferInvoice() {
  const refresh = useRefreshInvoice();
  return useMutation({ mutationFn: ({ id, reason }: { id: string; reason: string }) => api.post("/api/v1/stock-transfers/{id}/tax-invoice/cancel", { params: { id }, body: { reason } }), onSettled: refresh });
}
