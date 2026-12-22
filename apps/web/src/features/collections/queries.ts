"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- collection sheets (payment /api/v1/collection-sheets, WHS-21)

export const COLLECTION_PAGE_SIZE = 25;

export type CollectionFilter = { status?: string; salesmanId?: string; q?: string; from?: string; to?: string };
export type BillRef = { customerId: string; invoiceId: string };

export function useCollectionSheets(filter: CollectionFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.collections.list(filter, page),
    queryFn: () => api.get("/api/v1/collection-sheets", { query: { ...filter, page, size: COLLECTION_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** One sheet with its bills and the collections noted. Fetched only while it is open. */
export const useCollectionSheet = (id: string | null) =>
  useQuery({ queryKey: keys.collections.one(id ?? ""), queryFn: () => api.get("/api/v1/collection-sheets/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id) });

/** Branches, active salesmen, statuses and limits. */
export const useCollectionOptions = (enabled = true) =>
  useQuery({ queryKey: keys.collections.options, queryFn: () => api.get("/api/v1/collection-sheets/options"), staleTime: 5 * 60_000, enabled });

/** A customer's open bills with the sheet each is already on. Short-lived: another person may be tagging at the same time. */
export const useOpenInvoicesForCollection = (customerId: string) =>
  useQuery({ queryKey: keys.collections.openInvoices(customerId), queryFn: () => api.get("/api/v1/collection-sheets/open-invoices", { query: { customerId } }), enabled: Boolean(customerId), staleTime: 0, retry: false });

/** Assigned vs collected per salesman. */
export const useCollectionReport = (filter: { from?: string; to?: string; salesmanId?: string }, enabled = true) =>
  useQuery({ queryKey: keys.collections.report(filter), queryFn: () => api.get("/api/v1/collection-sheets/report", { query: filter }), enabled });

/** Takes a number from the COL series; never optimistic. One idempotency key per form. */
export function useCreateCollectionSheet() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: { salesmanId: string; branchId?: string; notes?: string; invoices: BillRef[] }; idempotencyKey: string }) => api.post("/api/v1/collection-sheets", { body, idempotencyKey }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.collections.all }),
  });
}

/** Every change sends the version the person saw and reloads, even after a refusal: somebody else may have changed the sheet. */
function useSheetAction<T>(send: (vars: T & { id: string; version: number }) => Promise<unknown>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: send, onSettled: () => qc.invalidateQueries({ queryKey: keys.collections.all }) });
}

export const useAddCollectionBills = () =>
  useSheetAction<{ invoices: BillRef[] }>(({ id, version, invoices }) => api.post("/api/v1/collection-sheets/{id}/bills", { params: { id }, body: { invoices }, ifMatch: version }));
export const useRemoveCollectionBill = () =>
  useSheetAction<{ lineId: string }>(({ id, version, lineId }) => api.delete("/api/v1/collection-sheets/{id}/bills/{lineId}", { params: { id, lineId }, ifMatch: version }));
export const useAddCollectionEntry = () =>
  useSheetAction<{ body: { lineId: string; amount: string; collectedOn: string; reference?: string; note?: string } }>(({ id, version, body }) =>
    api.post("/api/v1/collection-sheets/{id}/entries", { params: { id }, body, ifMatch: version }));
export const useRemoveCollectionEntry = () =>
  useSheetAction<{ entryId: string }>(({ id, version, entryId }) => api.delete("/api/v1/collection-sheets/{id}/entries/{entryId}", { params: { id, entryId }, ifMatch: version }));
export const useCloseCollectionSheet = () => useSheetAction<object>(({ id, version }) => api.post("/api/v1/collection-sheets/{id}/close", { params: { id }, ifMatch: version }));
export const useCancelCollectionSheet = () =>
  useSheetAction<{ reason: string }>(({ id, version, reason }) => api.post("/api/v1/collection-sheets/{id}/cancel", { params: { id }, body: { reason }, ifMatch: version }));
