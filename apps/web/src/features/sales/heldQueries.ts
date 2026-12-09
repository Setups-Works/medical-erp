"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import { HELD_PAGE_SIZE, type HeldStatusChoice } from "./heldUtils";

// ---------------------------------------------------------------- suspended bills (sales /api/v1/sales/held-bills, POS-09)

/** Filters as the screen holds them: status, a search text (2+ letters, already checked) and "only mine". */
export type HeldFilter = { status: HeldStatusChoice; q?: string; mine: boolean };

/** One page of held bills, newest first. The previous page stays on screen while the next loads. */
export function useHeldBills(filter: HeldFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.heldBills.list({ status: filter.status, q: filter.q, mine: filter.mine }, page),
    queryFn: () => api.get("/api/v1/sales/held-bills", { query: { status: filter.status, q: filter.q, mine: filter.mine ? true : undefined, page, size: HELD_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** One held bill with its lines (the side drawer). Fetched only while a row is open. */
export const useHeldBill = (id: string | null) =>
  useQuery({ queryKey: keys.heldBills.one(id ?? ""), queryFn: () => api.get("/api/v1/sales/held-bills/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id) });

/**
 * Discards a held bill under the version the person saw (If-Match). Settled, not success: a stale-version or "no longer
 * held" answer means the list and the drawer are out of date too.
 */
export function useDiscardHeldBill() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version }: { id: string; version: number }) => api.post("/api/v1/sales/held-bills/{id}/discard", { params: { id }, ifMatch: version }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.heldBills.all }),
  });
}
