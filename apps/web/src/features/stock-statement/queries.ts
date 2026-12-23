"use client";

import { keepPreviousData, useMutation, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- stock and sales statement (inventory /api/v1/stock-statements, WHS-17)

export const STATEMENT_PAGE_SIZE = 50;

export type StatementFilter = { month: string; manufacturerId?: string; q?: string };

/** One page of the month's statement, grouped by company on screen. The previous page stays while the next loads. */
export function useStockStatement(filter: StatementFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.stockStatement.page(filter, page),
    queryFn: () => api.get("/api/v1/stock-statements", { query: { ...filter, page, size: STATEMENT_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** Sends the company its own statement (to the address on its record). Never optimistic: it goes outside the business. */
export const useEmailStatement = () =>
  useMutation({ mutationFn: (body: { month: string; manufacturerId: string }) => api.post("/api/v1/stock-statements/email", { body }) });
