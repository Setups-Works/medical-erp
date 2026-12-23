"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- online orders, the shop's side (OMN-02, OMN-03, OMN-04, INT-06)

export const useOnlineOrders = (status: string, page: number, enabled: boolean) =>
  useQuery({ queryKey: keys.online.orders(status, page), queryFn: () => api.get("/api/v1/online-orders", { query: { status: status || undefined, page } }), enabled, refetchInterval: 60_000 });
export const useOnlineOrder = (id: string) => useQuery({ queryKey: keys.online.order(id), queryFn: () => api.get("/api/v1/online-orders/{id}", { params: { id } }), enabled: id !== "" });
export const useChannels = (enabled: boolean) => useQuery({ queryKey: keys.online.channels, queryFn: () => api.get("/api/v1/online-orders/channels"), enabled });
export const useListings = (code: string) => useQuery({ queryKey: keys.online.listings(code), queryFn: () => api.get("/api/v1/online-orders/channels/{code}/items", { params: { code } }) });
export const useMedicineSearch = (q: string) => useQuery({ queryKey: ["online-items", q], queryFn: () => api.get("/api/v1/items/search", { query: { q } }), enabled: q.trim().length >= 3, retry: false });

function useWrite<T, R>(fn: (v: T) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.online.all }); } });
}

type LineBody = { text: string; itemId?: string; qty?: number };
type ChannelBody = { enabled: boolean; branchId: string; rxAlways: boolean; rulesConfirmed: boolean; stockFeedUrl?: string; authHeader?: string; key?: string };
type Versioned = { id: string; version: number };

export const useMatchLines = () => useWrite(({ id, version, lines }: Versioned & { lines: LineBody[] }) => api.put("/api/v1/online-orders/{id}/lines", { params: { id }, body: { lines }, ifMatch: version }));
export const useAcceptOrder = () => useWrite(({ id, version }: Versioned) => api.post("/api/v1/online-orders/{id}/accept", { params: { id }, ifMatch: version }));
export const useRejectOrder = () => useWrite(({ id, version, reason }: Versioned & { reason: string }) => api.post("/api/v1/online-orders/{id}/reject", { params: { id }, body: { reason }, ifMatch: version }));
export const useMoveOrder = () => useWrite(({ id, version, status }: Versioned & { status: "READY" | "DISPATCHED" | "COMPLETED" | "CANCELLED" }) =>
  api.post("/api/v1/online-orders/{id}/status", { params: { id }, body: { status }, ifMatch: version }));
export const usePrescriptionFile = () => useMutation({ mutationFn: (id: string) => api.download("/api/v1/online-orders/{id}/prescription", { params: { id } }) });
export const useSaveChannel = () => useWrite(({ code, version, body }: { code: string; version: number; body: ChannelBody }) =>
  api.put("/api/v1/online-orders/channels/{code}", { params: { code }, body, ifMatch: version }));
export const useListItem = (code: string) => useWrite((body: { itemId: string; externalSku: string }) => api.put("/api/v1/online-orders/channels/{code}/items", { params: { code }, body }));
export const useUnlistItem = (code: string) => useWrite((itemId: string) => api.delete("/api/v1/online-orders/channels/{code}/items/{itemId}", { params: { code, itemId } }));
export const usePushStock = () => useWrite((code: string) => api.post("/api/v1/online-orders/channels/{code}/push-stock", { params: { code } }));
