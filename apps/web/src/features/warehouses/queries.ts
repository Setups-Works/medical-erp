"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { WarehouseRequest } from "@meno/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- warehouses (tenancy /api/v1/warehouses, MKT-06)

/** The warehouses, by branch then name. `active` narrows to open ones (the Add medicine pickers) or closed ones. */
export const useWarehouses = (filter: { branchId?: string; active?: boolean } = {}, enabled = true) =>
  useQuery({
    queryKey: keys.warehouses.list({ branchId: filter.branchId, active: filter.active }),
    queryFn: () => api.get("/api/v1/warehouses", { query: { branchId: filter.branchId, active: filter.active } }),
    enabled,
  });

export function useCreateWarehouse() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: WarehouseRequest) => api.post("/api/v1/warehouses", { body }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.warehouses.all }),
  });
}

export function useUpdateWarehouse() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: WarehouseRequest; version: number }) => api.put("/api/v1/warehouses/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.warehouses.all }),
  });
}
