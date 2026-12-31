"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { MarketplaceOrderRequest, SupplierOfferListRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- distributor marketplace (PUR-18)

export const OFFER_PAGE_SIZE = 25;
export type AskLine = { itemId: string; qty: string; offerKeys: string[] };

/** Live from every distributor, so it is never served from the cache as fresh. */
export const useMarketplaceItems = (q: string | undefined) =>
  useQuery({ queryKey: keys.trade.market(q ?? ""), queryFn: () => api.get("/api/v1/marketplace/items", { query: { q: q ?? "" } }), enabled: Boolean(q), staleTime: 0, retry: false });

export const useMarketplaceCompare = (lines: AskLine[]) =>
  useQuery({
    queryKey: keys.trade.marketCompare(lines),
    queryFn: () => api.post("/api/v1/marketplace/compare", { body: { lines } }),
    enabled: lines.length > 0,
    placeholderData: lines.length ? keepPreviousData : undefined,
    staleTime: 0,
    retry: false,
  });

export function usePlaceMarketplaceOrders() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: MarketplaceOrderRequest; idempotencyKey: string }) => api.post("/api/v1/marketplace/orders", { body, idempotencyKey }),
    onSettled: () => {
      void qc.invalidateQueries({ queryKey: keys.trade.all });
      void qc.invalidateQueries({ queryKey: keys.purchase.ordersAll });
    },
  });
}

export const useOfferLists = (enabled: boolean) => useQuery({ queryKey: keys.trade.offerLists, queryFn: () => api.get("/api/v1/supplier-offers/lists"), enabled });

export const useOfferLines = (supplierId: string, unmatched: boolean, page: number) =>
  useQuery({
    queryKey: keys.trade.offerLines(supplierId, unmatched, page),
    queryFn: () => api.get("/api/v1/supplier-offers/lists/{supplierId}/lines", { params: { supplierId }, query: { unmatched, page, size: OFFER_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled: supplierId !== "",
  });

function useMarketRefresh() {
  const qc = useQueryClient();
  return () => void qc.invalidateQueries({ queryKey: keys.trade.marketAll });
}

export function useLoadOfferList() {
  const refresh = useMarketRefresh();
  return useMutation({ mutationFn: ({ supplierId, body }: { supplierId: string; body: SupplierOfferListRequest }) => api.put("/api/v1/supplier-offers/lists/{supplierId}", { params: { supplierId }, body }), onSuccess: refresh });
}

export function useRemoveOfferList() {
  const refresh = useMarketRefresh();
  return useMutation({ mutationFn: ({ supplierId, version }: { supplierId: string; version: number }) => api.delete("/api/v1/supplier-offers/lists/{supplierId}", { params: { supplierId }, ifMatch: version }), onSettled: refresh });
}

export function useMatchOffer() {
  const refresh = useMarketRefresh();
  return useMutation({ mutationFn: ({ id, itemId }: { id: string; itemId: string }) => api.post("/api/v1/supplier-offers/lines/{id}/match", { params: { id }, body: { itemId } }), onSuccess: refresh });
}
