"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { PurchaseOrderRequest, PurchaseOrderUpdateRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- purchase orders (purchase /api/v1/purchase-orders, PUR-01)

export const ORDER_PAGE_SIZE = 25;

/** Filters as the screen holds them (all optional; `q` is searched from 2 letters, dates are yyyy-MM-dd). */
export type OrderFilter = { status?: string; supplierId?: string; branchId?: string; q?: string; from?: string; to?: string };

/** One page of purchase orders, newest first. The previous page stays on screen while the next loads. */
export function useOrders(filter: OrderFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.purchase.orders(filter, page),
    queryFn: () => api.get("/api/v1/purchase-orders", { query: { ...filter, page, size: ORDER_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** One order with its lines (the side drawer). Fetched only while a row is open. */
export const useOrder = (id: string | null) =>
  useQuery({ queryKey: keys.purchase.order(id ?? ""), queryFn: () => api.get("/api/v1/purchase-orders/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id) });

/** The supplier's email and every attempt to email this order. A 404 is an older server without order emails. */
export const useOrderEmails = (id: string) =>
  useQuery({ queryKey: keys.purchase.orderEmails(id), queryFn: () => api.get("/api/v1/purchase-orders/{id}/emails", { params: { id } }) });

export function useEmailOrder(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: () => api.post("/api/v1/purchase-orders/{id}/email", { params: { id } }),
    // Settled: a refused email is an attempt on record too.
    onSettled: () => qc.invalidateQueries({ queryKey: keys.purchase.orderEmails(id) }),
  });
}

/** Branches the person may order for, the limits and the statuses (needs purchase.order.manage). */
export const useOrderOptions = (enabled = true) =>
  useQuery({ queryKey: keys.purchase.orderOptions, queryFn: () => api.get("/api/v1/purchase-orders/options"), staleTime: 5 * 60_000, enabled });

/**
 * The supplier's agreed rates, for defaulting a line's rate. Up to 200 rows (the API's page maximum); a person without
 * purchase.supplierprice.view gets a 403, which only means the rate starts empty, so it is not retried or shown.
 */
export const useRateLookup = (supplierId: string) =>
  useQuery({
    queryKey: keys.purchase.priceLookup(supplierId),
    queryFn: () => api.get("/api/v1/suppliers/{supplierId}/prices", { params: { supplierId }, query: { page: 0, size: 200 } }),
    enabled: Boolean(supplierId),
    retry: false,
    staleTime: 60_000,
  });

/**
 * Creates a draft order. Never optimistic: it takes a number from the branch's series. `idempotencyKey` is generated once
 * per form (kept in the screen's state) so a retry after a dropped connection returns the same order, not a second one.
 */
export function useCreateOrder() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: PurchaseOrderRequest; idempotencyKey: string }) => api.post("/api/v1/purchase-orders", { body, idempotencyKey }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.purchase.ordersAll }),
  });
}

/** Replaces a draft under the version the person loaded (If-Match). */
export function useUpdateOrder() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, body }: { id: string; version: number; body: PurchaseOrderUpdateRequest }) => api.put("/api/v1/purchase-orders/{id}", { params: { id }, body, ifMatch: version }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.purchase.ordersAll }),
  });
}

/** DRAFT → ISSUED under the version the person saw (If-Match). */
export function useIssueOrder() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version }: { id: string; version: number }) => api.post("/api/v1/purchase-orders/{id}/issue", { params: { id }, ifMatch: version }),
    // Settled, not success: a stale-version answer means the list is out of date too.
    onSettled: () => qc.invalidateQueries({ queryKey: keys.purchase.ordersAll }),
  });
}

/** DRAFT or ISSUED → CANCELLED with a reason, under the version the person saw. */
export function useCancelOrder() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/purchase-orders/{id}/cancel", { params: { id }, body: { reason }, ifMatch: version }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.purchase.ordersAll }),
  });
}

/** The four headline tiles of the Purchase dashboard (PUR-12). Needs purchase.dashboard.view; the API checks it. */
export const usePurchaseDashboard = () =>
  useQuery({ queryKey: keys.purchase.dashboard, queryFn: () => api.get("/api/v1/dashboard/purchase") });

// ---------------------------------------------------------------- purchase invoices (purchase /api/v1/purchase-invoices, PUR-02, read only)

export const INVOICE_PAGE_SIZE = 25;

/** Filters as the screen holds them (all optional; `q` is searched from 2 letters, dates are yyyy-MM-dd). */
export type InvoiceFilter = { status?: string; supplierId?: string; branchId?: string; q?: string; from?: string; to?: string };

/** One page of purchase invoices, newest first. The previous page stays on screen while the next loads. */
export function useInvoices(filter: InvoiceFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.purchase.invoices(filter, page),
    queryFn: () => api.get("/api/v1/purchase-invoices", { query: { ...filter, page, size: INVOICE_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

// ---------------------------------------------------------------- purchase price analysis (PUR-09, PUR-15)

export const PRICE_ANALYSIS_PAGE_SIZE = 25;

export type PriceAnalysisFilter = {
  q?: string;
  supplierId?: string;
  branchId?: string;
  from?: string;
  to?: string;
};

/** Medicine-level posted-purchase price summary, with lowest, highest and latest supplier rates. */
export function usePriceAnalysisItems(filter: PriceAnalysisFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.purchase.priceAnalysisItems(filter, page),
    queryFn: () => api.get("/api/v1/purchase/price-analysis/items", {
      query: { ...filter, page, size: PRICE_ANALYSIS_PAGE_SIZE },
    }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** One medicine's posted purchase rate history across suppliers and time. */
export function usePriceAnalysisDetail(itemId: string | null, filter: PriceAnalysisFilter, page: number) {
  return useQuery({
    queryKey: keys.purchase.priceAnalysisDetail(itemId ?? "", filter, page),
    queryFn: () => api.get("/api/v1/purchase/price-analysis/items/{itemId}", {
      params: { itemId: itemId ?? "" },
      query: { ...filter, page, size: PRICE_ANALYSIS_PAGE_SIZE },
    }),
    enabled: Boolean(itemId),
    placeholderData: keepPreviousData,
  });
}
