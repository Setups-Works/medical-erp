"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- notify when available (CRM-11)

export const STOCK_REQUEST_PAGE_SIZE = 25;
export type StockRequestFilter = { status?: string; q?: string };

export const useStockRequestOptions = (enabled = true) => useQuery({ queryKey: keys.stockRequests.options, queryFn: () => api.get("/api/v1/stock-requests/options"), enabled });
export const useStockRequests = (filter: StockRequestFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.stockRequests.list(filter, page), queryFn: () => api.get("/api/v1/stock-requests", { query: { ...filter, page, size: STOCK_REQUEST_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });

function useWrite<T>(fn: (v: T) => Promise<unknown>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.stockRequests.all }); } });
}

type Body = { id: string; branchId: string; customerId: string; itemId: string; qty: string; note?: string };
/** The id is made once per form, so a double click or a retry records one request. */
export const useRecordStockRequest = () => useWrite((body: Body) => api.post("/api/v1/stock-requests", { body }));
export function useCheckStockRequests() {
  const qc = useQueryClient();
  return useMutation({ mutationFn: () => api.post("/api/v1/stock-requests/check"), onSettled: () => { void qc.invalidateQueries({ queryKey: keys.stockRequests.all }); } });
}
export const useFulfilStockRequest = () => useWrite(({ id, version }: { id: string; version: number }) => api.post("/api/v1/stock-requests/{id}/fulfil", { params: { id }, ifMatch: version }));
export const useCancelStockRequest = () => useWrite(({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/stock-requests/{id}/cancel", { params: { id }, body: { reason }, ifMatch: version }));
