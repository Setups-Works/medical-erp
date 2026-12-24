"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { TradeOrderRequest } from "@marunthagam/api-client";
import type { InviteRetailerValues, JoinDistributorValues } from "@marunthagam/validation";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- online ordering (trade, MKT-03)

export const TRADE_PAGE_SIZE = 25;
export type OrderLineInput = { distributorItemId: string; qty: string };

export const useTradeConnections = (enabled = true) => useQuery({ queryKey: keys.trade.connections, queryFn: () => api.get("/api/v1/trade-connections"), enabled });

export const useDistributorOrders = (status: string | undefined, page: number, enabled = true) =>
  useQuery({
    queryKey: keys.trade.orders(status, page),
    queryFn: () => api.get("/api/v1/distributor-orders", { query: { status, page, size: TRADE_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });

export const useDistributorOrder = (id: string | null) =>
  useQuery({ queryKey: keys.trade.order(id ?? ""), queryFn: () => api.get("/api/v1/distributor-orders/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id) });

/** Live from the distributor, so it is never served from the cache as fresh. */
export const useDistributorItems = (connectionId: string, q: string | undefined) =>
  useQuery({
    queryKey: keys.trade.items(connectionId, q ?? ""),
    queryFn: () => api.get("/api/v1/distributor-orders/connections/{connectionId}/items", { params: { connectionId }, query: { q: q ?? "" } }),
    enabled: Boolean(connectionId && q),
    staleTime: 0,
    retry: false,
  });

/** The price of the whole order now. Its quoteRef goes with the order, so a price that changed since is refused. */
export const useDistributorQuote = (connectionId: string, lines: OrderLineInput[]) =>
  useQuery({
    queryKey: keys.trade.quote(connectionId, lines),
    queryFn: () => api.post("/api/v1/distributor-orders/connections/{connectionId}/quote", { params: { connectionId }, body: { lines } }),
    enabled: Boolean(connectionId && lines.length),
    placeholderData: lines.length ? keepPreviousData : undefined,
    staleTime: 0,
    retry: false,
  });

/** Everything a link or an order touches: purchase orders here too. */
function useRefresh() {
  const qc = useQueryClient();
  return () => {
    void qc.invalidateQueries({ queryKey: keys.trade.all });
    void qc.invalidateQueries({ queryKey: keys.purchase.ordersAll });
  };
}

export function useJoinDistributor() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: (body: JoinDistributorValues) => api.post("/api/v1/trade-connections/join", { body }), onSuccess: refresh });
}

export function useInviteRetailer() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: (body: InviteRetailerValues) => api.post("/api/v1/trade-connections/invites", { body }), onSuccess: refresh });
}

export function useEndConnection() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: ({ id, version }: { id: string; version: number }) => api.post("/api/v1/trade-connections/{id}/end", { params: { id }, ifMatch: version }), onSettled: refresh });
}

export function useSetStockView() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ id, version, showStockQty }: { id: string; version: number; showStockQty: boolean }) => api.put("/api/v1/trade-connections/{id}/stock-view", { params: { id }, body: { showStockQty }, ifMatch: version }),
    onSettled: refresh,
  });
}

/** `itemId` left out adds the distributor's medicine as a new one of ours. */
export function useMatchItem(connectionId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { distributorItemId: string; itemId?: string }) => api.post("/api/v1/distributor-orders/connections/{connectionId}/matches", { params: { connectionId }, body }),
    onSuccess: (_, body) => {
      void qc.invalidateQueries({ queryKey: keys.trade.all });
      if (!body.itemId) void qc.invalidateQueries({ queryKey: ["catalog"] });
    },
  });
}

export function usePlaceOrder() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: ({ body, idempotencyKey }: { body: TradeOrderRequest; idempotencyKey: string }) => api.post("/api/v1/distributor-orders", { body, idempotencyKey }), onSettled: refresh });
}

export function useSendOrder() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: (id: string) => api.post("/api/v1/distributor-orders/{id}/send", { params: { id } }), onSettled: refresh });
}

export function useWithdrawOrder() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: ({ id, reason }: { id: string; reason: string }) => api.post("/api/v1/distributor-orders/{id}/withdraw", { params: { id }, body: { reason } }), onSettled: refresh });
}
