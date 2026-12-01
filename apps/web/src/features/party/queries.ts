"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- supplier list (party /api/v1/suppliers, PTY-01)

export const SUPPLIER_PAGE_SIZE = 25;

/** Filters as the screen holds them: a search text and whether inactive ones show (undefined = all). */
export type SupplierFilter = { q?: string; active?: boolean };

/** One page of suppliers. The previous page stays on screen while the next loads (no flicker while typing). */
export function useSuppliers(filter: SupplierFilter, page: number) {
  return useQuery({
    queryKey: keys.party.suppliers(filter, page),
    queryFn: () => api.get("/api/v1/suppliers", { query: { ...filter, page, size: SUPPLIER_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

/** One supplier's profile (Supplier details, PTY-01). A 404 means unknown, not a supplier, or not this pharmacy's. */
export const useSupplier = (id: string) =>
  useQuery({ queryKey: keys.party.supplier(id), queryFn: () => api.get("/api/v1/suppliers/{id}", { params: { id } }), enabled: Boolean(id) });
