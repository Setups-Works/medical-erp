"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { ShortBookRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- reorder management (/inventory/reorder)

export const useReorderSuggestions = (branchId: string | undefined, enabled: boolean) =>
  useQuery({ queryKey: keys.purchase.reorder(branchId ?? ""), queryFn: () => api.get("/api/v1/reorder/suggestions", { query: { branchId } }), placeholderData: keepPreviousData, enabled });

export const useShortBook = (branchId: string | undefined, enabled: boolean) =>
  useQuery({ queryKey: keys.purchase.shortBook(branchId ?? ""), queryFn: () => api.get("/api/v1/short-book", { query: { branchId } }), enabled });

/** Active medicines by name, composition, code or barcode, for adding to the short book. */
export const useMedicineSearch = (q: string | undefined) =>
  useQuery({ queryKey: keys.catalog.search(q ?? ""), queryFn: () => api.get("/api/v1/items/search", { query: { q: q ?? "", limit: 10 } }), enabled: Boolean(q), placeholderData: keepPreviousData });

/** Every short book write changes both lists. */
function useReorderRefresh() {
  const qc = useQueryClient();
  return () => Promise.all([qc.invalidateQueries({ queryKey: keys.purchase.reorderAll }), qc.invalidateQueries({ queryKey: keys.purchase.shortBookAll })]);
}

export function useAddShortBook() {
  const done = useReorderRefresh();
  return useMutation({ mutationFn: (body: ShortBookRequest) => api.post("/api/v1/short-book", { body }), onSettled: done });
}

export function useCloseShortBook() {
  const done = useReorderRefresh();
  return useMutation({
    mutationFn: ({ id, version, outcome, purchaseOrderId }: { id: string; version: number; outcome: "ORDERED" | "CLOSED"; purchaseOrderId?: string }) =>
      api.post("/api/v1/short-book/{id}/close", { params: { id }, body: { outcome, purchaseOrderId }, ifMatch: version }),
    onSettled: done,
  });
}
