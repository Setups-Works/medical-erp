"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- free-quantity schemes (pricing /api/v1/free-qty-schemes, PRC-04)

export const SCHEME_PAGE_SIZE = 25;

export type SchemeUse = "SALE" | "PURCHASE" | "BOTH";
export type SchemeState = "CURRENT" | "UPCOMING" | "ENDED" | "OFF";
export type SchemeFilter = { q?: string; use?: SchemeUse; state?: SchemeState };

/** One page of schemes; the previous page stays while the next loads. */
export function useFreeQtySchemes(filter: SchemeFilter, page: number) {
  return useQuery({
    queryKey: keys.pricing.schemes(filter, page),
    queryFn: () => api.get("/api/v1/free-qty-schemes", { query: { ...filter, page, size: SCHEME_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

export type SchemeBody = {
  appliesTo: SchemeUse;
  buyQty: string;
  freeQty: string;
  validFrom: string;
  validTo?: string;
  notes?: string;
};

export function useCreateFreeQtyScheme() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: SchemeBody & { itemId: string }) => api.post("/api/v1/free-qty-schemes", { body }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.pricing.schemesAll }),
  });
}

/** Change, switch off or on; `version` (the row's) goes as If-Match so a concurrent change is refused. */
export function useUpdateFreeQtyScheme() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, body }: { id: string; version: number; body: SchemeBody & { active: boolean } }) =>
      api.put("/api/v1/free-qty-schemes/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.pricing.schemesAll }),
  });
}

// ---------------------------------------------------------------- trade schemes (pricing /api/v1/trade-schemes, PRC-05 / PRC-10 / WHS-08)

export type TradeKind = "ITEM_PERCENT" | "VALUE_PERCENT" | "VALUE_FREE_GOODS";
export type TradeFilter = { q?: string; kind?: TradeKind; state?: SchemeState };

/** One page of trade schemes; the previous page stays while the next loads. */
export function useTradeSchemes(filter: TradeFilter, page: number) {
  return useQuery({
    queryKey: keys.pricing.trade(filter, page),
    queryFn: () => api.get("/api/v1/trade-schemes", { query: { ...filter, page, size: SCHEME_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** What a save sends. Amounts and percentages are decimal text. */
export type TradeSchemeBody = {
  name: string;
  minSpend?: string;
  discountPct?: string;
  freeItemId?: string;
  freeQty?: string;
  validFrom: string;
  validTo?: string;
  notes?: string;
};

export function useCreateTradeScheme() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: TradeSchemeBody & { kind: TradeKind; itemId?: string; partyId?: string }) => api.post("/api/v1/trade-schemes", { body }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.pricing.tradeAll }),
  });
}

/** Change, switch off or on; `version` goes as If-Match so a concurrent change is refused. The kind, medicine and retailer are fixed. */
export function useUpdateTradeScheme() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, body }: { id: string; version: number; body: TradeSchemeBody & { active: boolean } }) =>
      api.put("/api/v1/trade-schemes/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.pricing.tradeAll }),
  });
}

/** "What would apply to this bill": nothing is saved, so it is a mutation in shape only. */
export function useEvaluateBill() {
  return useMutation({
    mutationFn: (body: { partyId?: string; date?: string; lines: { itemId: string; amount: string }[] }) => api.post("/api/v1/trade-schemes/evaluate", { body }),
  });
}
