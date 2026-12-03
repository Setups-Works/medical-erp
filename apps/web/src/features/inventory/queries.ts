"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** The six headline tiles of the Inventory dashboard (DSH-04). Needs inventory.dashboard.view; the API checks it. */
export const useInventoryDashboard = () =>
  useQuery({ queryKey: keys.inventory.dashboard, queryFn: () => api.get("/api/v1/dashboard/inventory") });

// ---------------------------------------------------------------- stock overview (inventory /api/v1/stock, RPT-04 / INV-10)

export const STOCK_PAGE_SIZE = 25;
export const MOVEMENT_PAGE_SIZE = 25;

/** What the stock list can show, as the API takes it. */
export type StockView = "ALL" | "IN_STOCK" | "NEAR_EXPIRY" | "EXPIRED";
export type StockFilter = { q?: string; view?: StockView };

/** One page of medicines with stock on hand, totals for the whole filter. The previous page stays while the next loads. */
export function useStock(filter: StockFilter, page: number) {
  return useQuery({
    queryKey: keys.inventory.stock(filter, page),
    queryFn: () => api.get("/api/v1/stock", { query: { ...filter, page, size: STOCK_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** The batches of one medicine (empty ones included, so a sold-out batch is still visible). Loads only while its drawer is open. */
export const useStockBatches = (itemId: string) =>
  useQuery({
    queryKey: keys.inventory.batches(itemId),
    queryFn: () => api.get("/api/v1/stock/items/{itemId}/batches", { params: { itemId }, query: { includeEmpty: true } }),
    enabled: Boolean(itemId),
  });

/** One page of a medicine's stock movements, newest first. */
export const useStockMovements = (itemId: string, page: number, enabled: boolean) =>
  useQuery({
    queryKey: keys.inventory.movements(itemId, page),
    queryFn: () => api.get("/api/v1/stock/items/{itemId}/movements", { params: { itemId }, query: { page, size: MOVEMENT_PAGE_SIZE } }),
    enabled: Boolean(itemId) && enabled,
    placeholderData: keepPreviousData,
  });
