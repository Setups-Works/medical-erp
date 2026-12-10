"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** Report page size, and the API's largest page for one supplier's orders. */
export const PENDING_PAGE_SIZE = 50;
export const PENDING_SUPPLIER_SIZE = 200;

export type PendingFilter = { supplierId?: string; q?: string; orderId?: string[] };

/**
 * Lines still to come on issued orders (PUR-19). The key sits under goods receipts, so saving or cancelling a note
 * reloads it.
 */
export function usePendingOrderLines(filter: PendingFilter, page: number, size: number, enabled = true) {
  return useQuery({
    queryKey: keys.goodsReceipts.pendingLines(filter, page, size),
    queryFn: () => api.get("/api/v1/purchase-orders/pending-lines", { query: { ...filter, orderId: filter.orderId?.join(","), page, size } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}
