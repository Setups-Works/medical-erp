"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import type { Paths } from "@meno/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- audit report (audit /api/v1/audit-events)

/** Filters as the API takes them (generated from the spec); undefined means "any". `to` is exclusive. */
export type AuditFilter = Omit<NonNullable<Paths["/api/v1/audit-events"]["get"]["parameters"]["query"]>, "page" | "size">;

export const AUDIT_PAGE_SIZE = 50;

/** People, kinds of record and actions for the filter bar; they change rarely. */
export const useAuditOptions = () => useQuery({ queryKey: keys.audit.options, queryFn: () => api.get("/api/v1/audit-events/options"), staleTime: 5 * 60_000 });

/** One page of entries, newest first. The previous page stays on screen while the next loads. */
export function useAuditEvents(filter: AuditFilter, page: number) {
  return useQuery({
    queryKey: keys.audit.list(filter, page),
    queryFn: () => api.get("/api/v1/audit-events", { query: { ...filter, page, size: AUDIT_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

// ---------------------------------------------------------------- purchase history, all suppliers (reporting, RPT-03)

export const PURCHASE_HISTORY_PAGE_SIZE = 25;

/** Filters as the API takes them; undefined means "any". `q` needs 2+ letters (the screen only sends it then). */
export type PurchaseHistoryFilter = { q?: string; status?: "POSTED" | "REVERSED"; from?: string; to?: string };

/** One page of purchase invoices with the totals of the whole filtered set. The previous page stays while the next loads. */
export function usePurchaseHistory(filter: PurchaseHistoryFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.reports.purchaseInvoices(filter, page),
    queryFn: () => api.get("/api/v1/reports/purchase", { query: { ...filter, page, size: PURCHASE_HISTORY_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
}

/** One page of what was bought, medicine by medicine (posted invoices only). */
export function usePurchaseHistoryItems(filter: Pick<PurchaseHistoryFilter, "from" | "to">, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.reports.purchaseItems(filter, page),
    queryFn: () => api.get("/api/v1/reports/purchase/items", { query: { ...filter, page, size: PURCHASE_HISTORY_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
}

/** One page of what was bought, supplier by supplier (posted invoices only). */
export function usePurchaseHistorySuppliers(filter: Pick<PurchaseHistoryFilter, "from" | "to">, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.reports.purchaseSuppliers(filter, page),
    queryFn: () => api.get("/api/v1/reports/purchase/suppliers", { query: { ...filter, page, size: PURCHASE_HISTORY_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
}

// ---------------------------------------------------------------- item-wise sales (reporting, RPT-02)

export const SALES_ITEMS_PAGE_SIZE = 25;

/** Filters as the API takes them; undefined means "any". `q` needs 2+ letters (the screen only sends it then). */
export type SalesItemsFilter = { q?: string; from?: string; to?: string };

/** One page of what sold, medicine by medicine (posted invoices only). The previous page stays while the next loads. */
export function useSalesItems(filter: SalesItemsFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.reports.salesItems(filter, page),
    queryFn: () => api.get("/api/v1/reports/sales/items", { query: { ...filter, page, size: SALES_ITEMS_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
}

// ---------------------------------------------------------------- batch-wise sales and traceability (reporting, RPT-14)

export const BATCH_SALES_PAGE_SIZE = 25;

/** Filters as the API takes them; undefined means "any". `q` needs 2+ letters (the screen only sends it then). */
export type BatchSalesFilter = { q?: string; from?: string; to?: string };

/** One page of what sold, batch by batch (posted invoices only). The previous page stays while the next loads. */
export function useBatchSales(filter: BatchSalesFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.reports.batchSales(filter, page),
    queryFn: () => api.get("/api/v1/reports/sales/batches", { query: { ...filter, page, size: BATCH_SALES_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
}

/** Who received one batch of one medicine (posted invoices only), newest invoice first. Only runs once a batch is picked. */
export function useBatchRecipients(batch: { itemId: string; batchNo: string } | null, range: Pick<BatchSalesFilter, "from" | "to">, page: number) {
  const filter = { itemId: batch?.itemId, batchNo: batch?.batchNo, ...range };
  return useQuery({
    queryKey: keys.reports.batchRecipients(filter, page),
    queryFn: () => api.get("/api/v1/reports/sales/batches/recipients", { query: { itemId: batch?.itemId ?? "", batchNo: batch?.batchNo ?? "", ...range, page, size: BATCH_SALES_PAGE_SIZE } }),
    enabled: batch !== null,
    placeholderData: keepPreviousData,
  });
}

// ---------------------------------------------------------------- discount report (reporting, RPT-15)

export const DISCOUNT_PAGE_SIZE = 25;

/** Filters as the API takes them; undefined means "any". `q` needs 2+ letters (the screen only sends it then). */
export type DiscountFilter = { q?: string; from?: string; to?: string };

/** One page of discount given, medicine by medicine (posted invoices only). The previous page stays while the next loads. */
export function useDiscountItems(filter: DiscountFilter, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.reports.discountItems(filter, page),
    queryFn: () => api.get("/api/v1/reports/discounts/items", { query: { ...filter, page, size: DISCOUNT_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
}

/** One page of discount given, user by user (the user who made the bill). */
export function useDiscountUsers(filter: DiscountFilter, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.reports.discountUsers(filter, page),
    queryFn: () => api.get("/api/v1/reports/discounts/users", { query: { ...filter, page, size: DISCOUNT_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });
}
