"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { RecordCustomerReceiptRequest } from "@meno/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- customer receipts (receipt /api/v1/customer-receipts, ACC-02)

export const RECEIPT_PAGE_SIZE = 25;
/** The most invoices one receipt can be allocated to is the API's limit; the open-invoices read asks for up to this many. */
export const OPEN_INVOICES_SIZE = 200;

export type ReceiptStatusFilter = "RECORDED" | "CLEARED" | "REVERSED";
export type ReceiptFilter = { customerId?: string; status?: ReceiptStatusFilter; from?: string; to?: string; q?: string };

/** Modes (from the payment-mode master), branches and limits for the Record receipt form. */
export const useReceiptOptions = (enabled = true) =>
  useQuery({ queryKey: keys.receipt.options, queryFn: () => api.get("/api/v1/customer-receipts/options"), staleTime: 5 * 60_000, enabled });

/** One page of receipts with the tab counts and totals. The previous page stays on screen while the next loads. */
export function useCustomerReceipts(filter: ReceiptFilter, page: number) {
  return useQuery({
    queryKey: keys.receipt.list(filter, page),
    queryFn: () => api.get("/api/v1/customer-receipts", { query: { ...filter, page, size: RECEIPT_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** One receipt with its allocations; loads only while its drawer is open. */
export const useCustomerReceipt = (id: string) =>
  useQuery({ queryKey: keys.receipt.detail(id), queryFn: () => api.get("/api/v1/customer-receipts/{id}", { params: { id } }), enabled: Boolean(id) });

/**
 * The customer's open invoices in one branch (the Customer outstanding read), oldest due date first, for the allocation table.
 * Needs party.outstanding.view; without it the form still records an on-account receipt.
 */
export function useOpenInvoices(customerId: string, branchId: string, enabled: boolean) {
  return useQuery({
    queryKey: keys.party.customerOutstanding(customerId, { branchId, for: "receipt" }, 0),
    queryFn: () => api.get("/api/v1/customers/{customerId}/outstanding", { params: { customerId }, query: { branchId: branchId || undefined, page: 0, size: OPEN_INVOICES_SIZE } }),
    enabled: enabled && Boolean(customerId) && Boolean(branchId),
  });
}

/** A receipt changes what the customer pages show, so the ledger and outstanding reload with it. */
function useReload() {
  const qc = useQueryClient();
  return async () => {
    await Promise.all([qc.invalidateQueries({ queryKey: keys.receipt.all }), qc.invalidateQueries({ queryKey: keys.party.all })]);
  };
}

/** Never optimistic. The key is made once per open form, so a retry of the same submission returns the same receipt. */
export function useRecordReceipt() {
  const reload = useReload();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: RecordCustomerReceiptRequest; idempotencyKey: string }) => api.post("/api/v1/customer-receipts", { body, idempotencyKey }),
    onSuccess: reload,
  });
}

export function useClearReceipt() {
  const reload = useReload();
  return useMutation({
    mutationFn: ({ id, version }: { id: string; version: number }) => api.post("/api/v1/customer-receipts/{id}/clear", { params: { id }, ifMatch: version }),
    onSuccess: reload,
  });
}

export function useReverseReceipt() {
  const reload = useReload();
  return useMutation({
    mutationFn: ({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/customer-receipts/{id}/reverse", { params: { id }, body: { reason }, ifMatch: version }),
    onSuccess: reload,
  });
}
