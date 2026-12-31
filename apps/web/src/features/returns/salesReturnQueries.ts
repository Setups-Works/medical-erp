"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { NoBillReturnRequest, SalesReturnCreateRequest, SalesReturnUpdateRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- sales returns, the history (returns /api/v1/sales-returns, RET-01, read only)

export const SALES_RETURN_PAGE_SIZE = 25;

/** Filters as the screen holds them (all optional; `q` is searched from 2 letters, dates are yyyy-MM-dd). */
export type SalesReturnFilter = { q?: string; status?: string; reason?: string; from?: string; to?: string };

/** One page of sales returns, newest first, with the figures of the whole filtered set. The previous page stays on screen while the next loads. */
export function useSalesReturns(filter: SalesReturnFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.sales.returns(filter, page),
    queryFn: () => api.get("/api/v1/sales-returns", { query: { ...filter, page, size: SALES_RETURN_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
    retry: false,
  });
}

/** One return with its lines (the side drawer). Fetched only while a row is open. */
export const useSalesReturn = (id: string | null) =>
  useQuery({ queryKey: keys.sales.returnDetail(id ?? ""), queryFn: () => api.get("/api/v1/sales-returns/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id), retry: false });

/** Posts a draft under the version seen: saleable stock goes back and the credit note is raised. */
export function usePostSalesReturn() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, settleMode, idempotencyKey }: { id: string; version: number; settleMode: string; idempotencyKey: string }) =>
      api.post("/api/v1/sales-returns/{id}/post", { params: { id }, ifMatch: version, idempotencyKey, body: { settleMode } }),
    onSettled: (_data, _error, { id }) => Promise.all([["sales", "returns"], keys.sales.returnDetail(id), keys.inventory.all, keys.pos.all].map((queryKey) => qc.invalidateQueries({ queryKey }))),
  });
}

/** The reasons and statuses for the filters: never hard-coded in the screen. */
export const useSalesReturnOptions = (enabled = true) =>
  useQuery({ queryKey: keys.sales.returnOptions, queryFn: () => api.get("/api/v1/sales-returns/options"), staleTime: 5 * 60_000, enabled });

// ---------------------------------------------------------------- new sales return (RET-01, needs returns.sales.manage)

/** Posted invoices a return can be made against, newest first. No previous-page placeholder: Enter in the search box picks the first hit, so stale hits must not stay on screen. `q` is invoice number or customer (2+ letters), blank lists the latest. */
export const useReturnableInvoices = (q: string | undefined, branchId: string | undefined, enabled = true) =>
  useQuery({
    queryKey: keys.sales.returnableInvoices(q ?? "", branchId ?? ""),
    queryFn: () => api.get("/api/v1/sales-returns/returnable-invoices", { query: { q, branchId } }),
    enabled,
    retry: false,
  });

/** One posted invoice with, for each line, how much was sold, already returned and can still go back. */
export const useReturnableInvoice = (invoiceId: string | null) =>
  useQuery({
    queryKey: keys.sales.returnableInvoice(invoiceId ?? ""),
    queryFn: () => api.get("/api/v1/sales-returns/returnable-invoices/{invoiceId}", { params: { invoiceId: invoiceId ?? "" } }),
    enabled: Boolean(invoiceId),
    retry: false,
  });

/** Saves a draft. `idempotencyKey` is made once per form attempt, so a retry returns the same return, not a second one. */
export function useCreateSalesReturn() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: SalesReturnCreateRequest; idempotencyKey: string }) => api.post("/api/v1/sales-returns", { body, idempotencyKey }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["sales", "returns"] }),
  });
}

/** What a branch sold lately, to take back without the bill (RET-09). Never cached for long: another counter may take the same pack back. */
export const useNoBillGoods = (branchId: string, q: string | undefined) =>
  useQuery({
    queryKey: keys.sales.noBillGoods(branchId, q ?? ""),
    queryFn: () => api.get("/api/v1/sales-returns/no-bill/goods", { query: { branchId, q: q ?? "" } }),
    enabled: Boolean(branchId && q),
    retry: false,
  });

/** Saves a draft return without the bill; the key makes a retry return the same draft. */
export function useCreateNoBillReturn() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: NoBillReturnRequest; idempotencyKey: string }) => api.post("/api/v1/sales-returns/no-bill", { body, idempotencyKey }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["sales", "returns"] }),
  });
}

/** Changes a draft under the version the person saw (If-Match). The invoice, number, date and branch stay. */
export function useUpdateSalesReturn() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, body }: { id: string; version: number; body: SalesReturnUpdateRequest }) => api.put("/api/v1/sales-returns/{id}", { params: { id }, ifMatch: version, body }),
    // Settled, not success: a stale-version answer means what is on screen is out of date too.
    onSettled: () => qc.invalidateQueries({ queryKey: ["sales"] }),
  });
}
