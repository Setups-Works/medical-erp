"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { SalesOrderRequest, SalesOrderUpdateRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- sales orders (sales /api/v1/sales-orders, WHS-01)

export const SALES_ORDER_PAGE_SIZE = 25;

/** Filters as the screen holds them (all optional; `q` is searched from 2 letters, dates are yyyy-MM-dd). */
export type SalesOrderFilter = { status?: string; customerId?: string; branchId?: string; q?: string; from?: string; to?: string; source?: string; incoming?: boolean };

/** One page of sales orders, newest first. The previous page stays on screen while the next loads. */
export function useSalesOrders(filter: SalesOrderFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.salesOrders.list({ ...filter, incoming: filter.incoming ? "true" : undefined }, page),
    queryFn: () => api.get("/api/v1/sales-orders", { query: { ...filter, page, size: SALES_ORDER_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** The ways an order can come in and which count as incoming (needs only sales.order.view). */
export const useSalesOrderSources = (enabled = true) =>
  useQuery({ queryKey: keys.salesOrders.sources, queryFn: () => api.get("/api/v1/sales-orders/sources"), staleTime: 5 * 60_000, enabled });

/** One order with its lines (the side drawer). Fetched only while a row is open. */
export const useSalesOrder = (id: string | null) =>
  useQuery({ queryKey: keys.salesOrders.one(id ?? ""), queryFn: () => api.get("/api/v1/sales-orders/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id) });

/** Branches the person may order for, the limits, the statuses and the order sources (needs sales.order.manage). */
export const useSalesOrderOptions = (enabled = true) =>
  useQuery({ queryKey: keys.salesOrders.options, queryFn: () => api.get("/api/v1/sales-orders/options"), staleTime: 5 * 60_000, enabled });

/** A customer's credit position and discount terms, shown once they are picked on the new-order form. */
export const useCustomerTerms = (customerId: string) =>
  useQuery({
    queryKey: keys.salesOrders.terms(customerId),
    queryFn: () => api.get("/api/v1/sales-orders/customer-terms/{customerId}", { params: { customerId } }),
    enabled: Boolean(customerId),
    retry: false,
  });

/** The rate on the customer's price list for one medicine; empty when there is none. The rate can still be typed. */
export const fetchCustomerRate = (customerId: string, itemId: string) => api.get("/api/v1/sales-orders/customer-terms/{customerId}/rate", { params: { customerId }, query: { itemId } });

/**
 * Creates a draft order. Never optimistic: it takes a number from the branch's Sales order series. `idempotencyKey` is
 * generated once per form so a retry after a dropped connection returns the same order, not a second one.
 */
export function useCreateSalesOrder() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: SalesOrderRequest; idempotencyKey: string }) => api.post("/api/v1/sales-orders", { body, idempotencyKey }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.salesOrders.all }),
  });
}

/** Rewrites a draft under the version the person opened (If-Match). */
export function useUpdateSalesOrder() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, body }: { id: string; version: number; body: SalesOrderUpdateRequest }) => api.put("/api/v1/sales-orders/{id}", { params: { id }, body, ifMatch: version }),
    // Settled, not success: a stale-version answer means the list is out of date too.
    onSettled: () => qc.invalidateQueries({ queryKey: keys.salesOrders.all }),
  });
}

/** DRAFT → CONFIRMED (runs the credit check) under the version the person saw (If-Match). */
export function useConfirmSalesOrder() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version }: { id: string; version: number }) => api.post("/api/v1/sales-orders/{id}/confirm", { params: { id }, ifMatch: version }),
    // Settled, not success: a stale-version or credit answer means the list is out of date too.
    onSettled: () => qc.invalidateQueries({ queryKey: keys.salesOrders.all }),
  });
}

/** DRAFT or CONFIRMED → CANCELLED with a reason, under the version the person saw. */
export function useCancelSalesOrder() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/sales-orders/{id}/cancel", { params: { id }, body: { reason }, ifMatch: version }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.salesOrders.all }),
  });
}

// ---------------------------------------------------------------- pending orders, pick list, invoice from an order (WHS-02)

export const PENDING_PAGE_SIZE = 25;
export type PendingFilter = { q?: string; branchId?: string };

/** Confirmed orders with something still pending, oldest first. */
export function usePendingOrders(filter: PendingFilter, page: number, enabled = true) {
  return useQuery({ queryKey: keys.salesOrders.pending(filter, page), queryFn: () => api.get("/api/v1/sales-orders/pending", { query: { ...filter, page, size: PENDING_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });
}

/** What to pick for one order, earliest expiry first, with the shortfall that stays a backorder. */
export const usePickList = (id: string | null) =>
  useQuery({ queryKey: keys.salesOrders.pickList(id ?? ""), queryFn: () => api.get("/api/v1/sales-orders/{id}/pick-list", { params: { id: id ?? "" } }), enabled: Boolean(id) });

export type OrderInvoiceBody = { pharmacistId: string; paymentMode?: string; lines: { orderLineId: string; batchId: string; qty?: string; freeQty?: string }[] };

/** Raises and posts the invoice: stock leaves, so everything that shows stock or orders reloads. */
export function useInvoiceOrder() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body, key }: { id: string; body: OrderInvoiceBody; key: string }) => api.post("/api/v1/sales-orders/{id}/invoice", { params: { id }, body, idempotencyKey: key }),
    onSettled: () => {
      void qc.invalidateQueries({ queryKey: keys.salesOrders.all });
      void qc.invalidateQueries({ queryKey: keys.sales.all });
      void qc.invalidateQueries({ queryKey: ["inventory"] });
      void qc.invalidateQueries({ queryKey: ["stock-reservations"] });
    },
  });
}
