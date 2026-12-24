"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { RecordSupplierPaymentRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- supplier payments (payment /api/v1/supplier-payments, ACC-02)

export const PAYMENT_PAGE_SIZE = 25;
/** The most bills one payment can be allocated to is the API's limit; the open-bills read asks for up to this many. */
export const OPEN_BILLS_SIZE = 200;

export type PaymentStatusFilter = "RECORDED" | "CLEARED" | "REVERSED";
export type PaymentFilter = { supplierId?: string; status?: PaymentStatusFilter; from?: string; to?: string; q?: string };

/** Modes (from the payment-mode master), branches and limits for the Record payment form. */
export const usePaymentOptions = (enabled = true) =>
  useQuery({ queryKey: keys.payment.options, queryFn: () => api.get("/api/v1/supplier-payments/options"), staleTime: 5 * 60_000, enabled });

/** One page of payments with the tab counts and totals. The previous page stays on screen while the next loads. */
export function useSupplierPayments(filter: PaymentFilter, page: number) {
  return useQuery({
    queryKey: keys.payment.list(filter, page),
    queryFn: () => api.get("/api/v1/supplier-payments", { query: { ...filter, page, size: PAYMENT_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** One payment with its allocations; loads only while its drawer is open. */
export const useSupplierPayment = (id: string) =>
  useQuery({ queryKey: keys.payment.detail(id), queryFn: () => api.get("/api/v1/supplier-payments/{id}", { params: { id } }), enabled: Boolean(id) });

/**
 * The supplier's open bills in one branch (the Supplier outstanding read), oldest due date first, for the allocation table.
 * Needs party.outstanding.view; without it the form still records an on-account payment.
 */
export function useOpenBills(supplierId: string, branchId: string, enabled: boolean) {
  return useQuery({
    queryKey: keys.party.supplierOutstanding(supplierId, { branchId, for: "payment" }, 0),
    queryFn: () => api.get("/api/v1/suppliers/{supplierId}/outstanding", { params: { supplierId }, query: { branchId: branchId || undefined, page: 0, size: OPEN_BILLS_SIZE } }),
    enabled: enabled && Boolean(supplierId) && Boolean(branchId),
  });
}

/** A payment changes what the supplier pages show, so the ledger and outstanding reload with it. */
function useReload() {
  const qc = useQueryClient();
  return async () => {
    await Promise.all([qc.invalidateQueries({ queryKey: keys.payment.all }), qc.invalidateQueries({ queryKey: keys.party.all })]);
  };
}

/** Never optimistic. The key is made once per open form, so a retry of the same submission returns the same payment. */
export function useRecordPayment() {
  const reload = useReload();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: RecordSupplierPaymentRequest; idempotencyKey: string }) => api.post("/api/v1/supplier-payments", { body, idempotencyKey }),
    onSuccess: reload,
  });
}

export function useClearPayment() {
  const reload = useReload();
  return useMutation({
    mutationFn: ({ id, version }: { id: string; version: number }) => api.post("/api/v1/supplier-payments/{id}/clear", { params: { id }, ifMatch: version }),
    onSuccess: reload,
  });
}

export function useReversePayment() {
  const reload = useReload();
  return useMutation({
    mutationFn: ({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/supplier-payments/{id}/reverse", { params: { id }, body: { reason }, ifMatch: version }),
    onSuccess: reload,
  });
}
