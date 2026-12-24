"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { SubStockistCreateRequest, SubStockistSaleRequest, SubStockistSettleRequest, SubStockistUpdateRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- sub-stockists (sales /api/v1/sub-stockists, WHS-18)

export const SUB_PAGE_SIZE = 25;
export type SubStockistFilter = { q?: string; active?: boolean };

export const useSubStockists = (filter: SubStockistFilter, page: number, enabled: boolean) =>
  useQuery({ queryKey: keys.subStockists.list(filter, page), queryFn: () => api.get("/api/v1/sub-stockists", { query: { ...filter, page, size: SUB_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });

export const useSubStock = (id: string) => useQuery({ queryKey: keys.subStockists.part(id, "stock"), queryFn: () => api.get("/api/v1/sub-stockists/{id}/stock", { params: { id } }) });

export const useSubSupplies = (id: string, page: number) =>
  useQuery({ queryKey: keys.subStockists.part(id, "supplies", page), queryFn: () => api.get("/api/v1/sub-stockists/{id}/supplies", { params: { id }, query: { page, size: SUB_PAGE_SIZE } }), placeholderData: keepPreviousData });

export const useSubSales = (id: string, page: number) =>
  useQuery({ queryKey: keys.subStockists.part(id, "sales", page), queryFn: () => api.get("/api/v1/sub-stockists/{id}/sales", { params: { id }, query: { page, size: SUB_PAGE_SIZE } }), placeholderData: keepPreviousData });

export const useSubClaims = (id: string) => useQuery({ queryKey: keys.subStockists.part(id, "claims"), queryFn: () => api.get("/api/v1/sub-stockists/{id}/claims", { params: { id } }) });

export const useSubSettlements = (id: string) => useQuery({ queryKey: keys.subStockists.part(id, "settlements"), queryFn: () => api.get("/api/v1/sub-stockists/{id}/settlements", { params: { id } }) });

export const useSettlementPreview = (id: string, from: string, to: string) =>
  useQuery({
    queryKey: keys.subStockists.part(id, "preview", `${from}:${to}`),
    queryFn: () => api.get("/api/v1/sub-stockists/{id}/settlements/preview", { params: { id }, query: { from, to } }),
    enabled: Boolean(from && to && from <= to),
    retry: false,
  });

function useSubWrite<T, R>(mutationFn: (input: T) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn, onSettled: () => qc.invalidateQueries({ queryKey: keys.subStockists.all }) });
}

export const useCreateSubStockist = () => useSubWrite((body: SubStockistCreateRequest) => api.post("/api/v1/sub-stockists", { body }));

export const useUpdateSubStockist = () =>
  useSubWrite(({ id, version, body }: { id: string; version: number; body: SubStockistUpdateRequest }) => api.put("/api/v1/sub-stockists/{id}", { params: { id }, body, ifMatch: version }));

/** `idempotencyKey` is made once per form, so a retry records the sale once. */
export const useRecordSale = (id: string) =>
  useSubWrite(({ body, idempotencyKey }: { body: SubStockistSaleRequest; idempotencyKey: string }) => api.post("/api/v1/sub-stockists/{id}/sales", { params: { id }, body, idempotencyKey }));

export const useSettle = (id: string) =>
  useSubWrite(({ body, idempotencyKey }: { body: SubStockistSettleRequest; idempotencyKey: string }) => api.post("/api/v1/sub-stockists/{id}/settlements", { params: { id }, body, idempotencyKey }));

export const useCancelSale = (id: string) =>
  useSubWrite(({ saleId, version, reason }: { saleId: string; version: number; reason: string }) =>
    api.post("/api/v1/sub-stockists/{id}/sales/{saleId}/cancel", { params: { id, saleId }, body: { reason }, ifMatch: version }));

export const useCancelSettlement = (id: string) =>
  useSubWrite(({ settlementId, version, reason }: { settlementId: string; version: number; reason: string }) =>
    api.post("/api/v1/sub-stockists/{id}/settlements/{settlementId}/cancel", { params: { id, settlementId }, body: { reason }, ifMatch: version }));
