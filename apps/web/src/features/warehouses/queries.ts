"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { LocationMoveRequest, WarehouseRequest, WarehouseSettingRequest } from "@marunthagam/api-client";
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

// ------------------------------------------------ stock per location (inventory /api/v1/stock/locations, MKT-06)

export const LOCATION_PAGE_SIZE = 25;

/** Batch stock split by the warehouse that holds it. `unassigned` = stock never moved into a warehouse. */
export const useLocationStock = (filter: { branchId?: string; warehouseId?: string; unassigned?: boolean; q?: string }, page: number, enabled = true) =>
  useQuery({
    queryKey: keys.warehouses.stock(filter, page),
    queryFn: () => api.get("/api/v1/stock/locations", { query: { ...filter, page, size: LOCATION_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });

/** One Idempotency-Key per open form, so a retried submit never moves the stock twice. The ledger changes, so inventory reloads too. */
export function useMoveStock() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: LocationMoveRequest; idempotencyKey: string }) => api.post("/api/v1/stock/location-moves", { body, idempotencyKey }),
    onSuccess: () => Promise.all([qc.invalidateQueries({ queryKey: keys.warehouses.all }), qc.invalidateQueries({ queryKey: ["inventory"] })]),
  });
}

// ------------------------------------- default warehouses per branch (tenancy /api/v1/warehouse-settings, MKT-06)

/** Every branch with its default receiving and issuing warehouse (version 0 = none set yet). */
export const useWarehouseSettings = (enabled = true) =>
  useQuery({ queryKey: keys.warehouses.settings, queryFn: () => api.get("/api/v1/warehouse-settings"), enabled });

export function useUpdateWarehouseSetting() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ branchId, body, version }: { branchId: string; body: WarehouseSettingRequest; version: number }) =>
      api.put("/api/v1/warehouse-settings/{branchId}", { params: { branchId }, body, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.warehouses.all }),
  });
}
