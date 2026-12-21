"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- price lists (pricing /api/v1/price-lists, PRC-02)

export const PRICE_RATE_PAGE_SIZE = 25;

export const usePriceLists = (enabled: boolean) => useQuery({ queryKey: keys.priceLists, queryFn: () => api.get("/api/v1/price-lists"), enabled });

export const usePriceRates = (id: string, q: string | undefined, page: number) =>
  useQuery({
    queryKey: keys.priceRates(id, q, page),
    queryFn: () => api.get("/api/v1/price-lists/{id}/items", { params: { id }, query: { q, page, size: PRICE_RATE_PAGE_SIZE } }),
    enabled: id !== "",
    placeholderData: keepPreviousData,
  });

function useReload() {
  const qc = useQueryClient();
  return () => qc.invalidateQueries({ queryKey: keys.priceLists });
}

export function useSavePriceList() {
  const onSettled = useReload();
  return useMutation({
    mutationFn: ({ id, version, name, active }: { id?: string; version: number; name: string; active: boolean }) =>
      id ? api.put("/api/v1/price-lists/{id}", { params: { id }, body: { name, active }, ifMatch: version }) : api.post("/api/v1/price-lists", { body: { name } }),
    onSettled,
  });
}

export function useSetPriceRate(id: string) {
  const onSettled = useReload();
  return useMutation({
    mutationFn: ({ itemId, rate }: { itemId: string; rate: string }) => api.put("/api/v1/price-lists/{id}/items/{itemId}", { params: { id, itemId }, body: { rate } }),
    onSettled,
  });
}

export function useRemovePriceRate(id: string) {
  const onSettled = useReload();
  return useMutation({
    mutationFn: (itemId: string) => api.delete("/api/v1/price-lists/{id}/items/{itemId}", { params: { id, itemId } }),
    onSettled,
  });
}
