"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const PRICING_PAGE_SIZE = 25;
export type RuleFilter = { priceListId?: string; status?: string };

export const usePriceRules = (filter: RuleFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.distributorPricing.rules(filter, page), queryFn: () => api.get("/api/v1/price-rules", { query: { ...filter, page, size: PRICING_PAGE_SIZE } }), enabled, placeholderData: keepPreviousData });

export const useCompanyDiscounts = (status: string, page: number, enabled = true) =>
  useQuery({ queryKey: keys.distributorPricing.discounts({ status }, page), queryFn: () => api.get("/api/v1/company-discounts", { query: { status: status || undefined, page, size: PRICING_PAGE_SIZE } }), enabled, placeholderData: keepPreviousData });

/** What a customer pays for a medicine and why; asked once both are chosen. */
export const useRateCheck = (customerId: string, itemId: string) =>
  useQuery({ queryKey: keys.distributorPricing.check(customerId, itemId), queryFn: () => api.get("/api/v1/pricing/rate-check", { query: { customerId, itemId } }), enabled: Boolean(customerId && itemId), retry: false });

function useReload() {
  const qc = useQueryClient();
  return () => void qc.invalidateQueries({ queryKey: keys.distributorPricing.all });
}

export type RuleBody = { priceListId: string; scopeType: string; scopeId?: string; kind: string; pct: string };

export function useSavePriceRule() {
  const reload = useReload();
  return useMutation({
    mutationFn: ({ id, version, body, active }: { id?: string; version?: number; body: RuleBody; active?: boolean }) =>
      id ? api.put("/api/v1/price-rules/{id}", { params: { id }, body: { kind: body.kind, pct: body.pct, active: active ?? true }, ifMatch: version }) : api.post("/api/v1/price-rules", { body }),
    onSettled: reload,
  });
}

export type DiscountBody = { manufacturerId: string; priceListId?: string; discountPct: string; validFrom?: string; validTo?: string };

export function useSaveCompanyDiscount() {
  const reload = useReload();
  return useMutation({
    mutationFn: ({ id, version, body, active }: { id?: string; version?: number; body: DiscountBody; active?: boolean }) =>
      id ? api.put("/api/v1/company-discounts/{id}", { params: { id }, body: { discountPct: body.discountPct, validFrom: body.validFrom, validTo: body.validTo, active: active ?? true }, ifMatch: version }) : api.post("/api/v1/company-discounts", { body }),
    onSettled: reload,
  });
}
