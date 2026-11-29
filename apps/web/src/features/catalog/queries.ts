"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import type { Paths } from "@meno/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- medicine list (catalog /api/v1/items)

/** Filters as the API takes them (generated from the spec); undefined means "any". */
export type ItemFilter = Omit<NonNullable<Paths["/api/v1/items"]["get"]["parameters"]["query"]>, "page" | "size">;

export const ITEM_PAGE_SIZE = 50;

/** Manufacturers and dosage forms in use, and the schedule list, for the filter bar. */
export const useItemOptions = () => useQuery({ queryKey: keys.catalog.options, queryFn: () => api.get("/api/v1/items/options"), staleTime: 60_000 });

/** One page of medicines. The previous page stays on screen while the next loads (no flicker while typing). */
export function useItems(filter: ItemFilter, page: number) {
  return useQuery({
    queryKey: keys.catalog.list(filter, page),
    queryFn: () => api.get("/api/v1/items", { query: { ...filter, page, size: ITEM_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}
