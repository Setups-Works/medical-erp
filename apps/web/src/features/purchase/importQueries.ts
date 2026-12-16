"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { ImportMappingRequest } from "@meno/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- purchase import mapping (PUR-04)

export const useImportMapping = (supplierId: string) =>
  useQuery({ queryKey: keys.purchase.importMapping(supplierId), queryFn: () => api.get("/api/v1/purchase-import/mappings/{supplierId}", { params: { supplierId } }), enabled: supplierId !== "" });

export function useSaveImportMapping(supplierId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: ImportMappingRequest) => api.put("/api/v1/purchase-import/mappings/{supplierId}", { params: { supplierId }, body }),
    onSuccess: (saved) => qc.setQueryData(keys.purchase.importMapping(supplierId), saved),
  });
}

/** Active medicines by name, composition, code or barcode, to match a supplier's item. */
export const useImportMedicineSearch = (q: string | undefined) =>
  useQuery({ queryKey: keys.purchase.importMedicineSearch(q ?? ""), queryFn: () => api.get("/api/v1/items/search", { query: { q: q ?? "", limit: 8 } }), enabled: Boolean(q), placeholderData: keepPreviousData });
