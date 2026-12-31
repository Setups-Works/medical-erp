"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const QUOTATION_PAGE_SIZE = 25;
export type QuotationFilter = { status?: string; branchId?: string; q?: string };
export type NewQuotationBody = { branchId: string; customerName?: string; partyId?: string; notes?: string; validUntil?: string; billDiscountPct?: string; lines: { itemId: string; qty: string; discountPct?: string }[] };
export type ConvertPayment = { tender: string; amount: string; reference?: string; terminalId?: string };

export const useQuotationOptions = () => useQuery({ queryKey: keys.quotations.options, queryFn: () => api.get("/api/v1/sales/quotations/options"), staleTime: 5 * 60_000 });

const NUMBER = /^\d+(\.\d+)?$/;
/** The quotation being typed, as the server prices it; null until every line has a quantity it can price. */
export function quotationQuoteBody(branchId: string, partyId: string | undefined, billDiscountPct: string, rows: readonly { itemId: string; qty: string; discountPct?: string }[]): NewQuotationBody | null {
  const typed = (v?: string) => (v && NUMBER.test(v.trim()) ? v.trim() : undefined);
  if (!branchId || rows.length === 0 || rows.some((r) => !Number(typed(r.qty)))) return null;
  return { branchId, partyId, billDiscountPct: typed(billDiscountPct), lines: rows.map((r) => ({ itemId: r.itemId, qty: r.qty.trim(), discountPct: typed(r.discountPct) })) };
}

/** What a quotation being typed comes to. Saves nothing. */
export const useQuotationQuote = (body: NewQuotationBody | null) =>
  useQuery({ queryKey: keys.quotations.quote(body), queryFn: () => api.post("/api/v1/sales/quotations/quote", { body: body! }), enabled: body !== null, placeholderData: keepPreviousData, staleTime: 30_000, retry: false });

export const useQuotations = (filter: QuotationFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.quotations.list(filter, page), queryFn: () => api.get("/api/v1/sales/quotations", { query: { ...filter, page, size: QUOTATION_PAGE_SIZE } }), enabled, placeholderData: keepPreviousData });

export const useQuotation = (id: string) => useQuery({ queryKey: keys.quotations.detail(id), queryFn: () => api.get("/api/v1/sales/quotations/{id}", { params: { id } }), enabled: Boolean(id) });

/** Converting posts a bill, so the counter's and the sales lists reload too. */
function useReload() {
  const qc = useQueryClient();
  return () => {
    void qc.invalidateQueries({ queryKey: keys.quotations.all });
    void qc.invalidateQueries({ queryKey: keys.sales.all });
    void qc.invalidateQueries({ queryKey: ["inventory"] });
  };
}

export function useCreateQuotation() {
  const reload = useReload();
  return useMutation({ mutationFn: ({ body, key }: { body: NewQuotationBody; key: string }) => api.post("/api/v1/sales/quotations", { body, idempotencyKey: key }), onSuccess: reload });
}

export function useCancelQuotation() {
  const reload = useReload();
  return useMutation({ mutationFn: ({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/sales/quotations/{id}/cancel", { params: { id }, body: { reason }, ifMatch: version }), onSettled: reload });
}

export function useConvertQuotation() {
  const reload = useReload();
  return useMutation({
    mutationFn: ({ id, version, payments, safetyConfirmed, key }: { id: string; version: number; payments: ConvertPayment[]; safetyConfirmed?: string[]; key: string }) =>
      api.post("/api/v1/sales/quotations/{id}/convert", { params: { id }, body: { payments, safetyConfirmed }, ifMatch: version, idempotencyKey: key }),
    onSettled: reload,
  });
}
