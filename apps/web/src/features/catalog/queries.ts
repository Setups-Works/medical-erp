"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { CategoryUpdateRequest, ItemUpdateRequest, NewCategoryRequest, Paths, StorageConditionRequest } from "@meno/api-client";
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

// ---------------------------------------------------------------- one medicine (Edit medicine, CAT-01)

/** One medicine with its version (sent back as If-Match when saving). */
export const useItem = (id: string) =>
  useQuery({ queryKey: keys.catalog.detail(id), queryFn: () => api.get("/api/v1/items/{id}", { params: { id } }), enabled: Boolean(id) });

/** Who changed this medicine, newest first (Medicine details, CAT-20). Reloads after a save (the list invalidation covers it). */
export const useItemHistory = (id: string) =>
  useQuery({ queryKey: keys.catalog.history(id), queryFn: () => api.get("/api/v1/items/{id}/history", { params: { id } }), enabled: Boolean(id) });

/** Every active manufacturer, dosage forms in use and the schedule list, for the form. */
export const useItemFormOptions = () => useQuery({ queryKey: keys.catalog.formOptions, queryFn: () => api.get("/api/v1/items/form-options"), staleTime: 60_000 });

/** Saves the whole medicine under its version; the list, options and this medicine reload afterwards. */
export function useUpdateItem() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: ItemUpdateRequest; version: number }) =>
      api.put("/api/v1/items/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: (item) => {
      if (item.id) qc.setQueryData(keys.catalog.detail(item.id), item);
      void qc.invalidateQueries({ queryKey: keys.catalog.all, predicate: (q) => q.queryKey[1] !== "detail" });
    },
  });
}

// ---------------------------------------------------------------- categories and storage (CAT-06)

/** Every category and therapeutic class (both kinds, active and inactive): the tree is small, so one call. */
export const useCategories = () => useQuery({ queryKey: keys.catalog.categories, queryFn: () => api.get("/api/v1/item-categories") });

export function useCreateCategory() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: NewCategoryRequest) => api.post("/api/v1/item-categories", { body }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.catalog.categories }),
  });
}

/** Rename or make active / inactive, under the group's version. */
export function useUpdateCategory() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: CategoryUpdateRequest; version: number }) =>
      api.put("/api/v1/item-categories/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.catalog.categories }),
  });
}

export const useStorageConditions = () => useQuery({ queryKey: keys.catalog.storage, queryFn: () => api.get("/api/v1/storage-conditions") });

export function useCreateStorageCondition() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: StorageConditionRequest) => api.post("/api/v1/storage-conditions", { body }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.catalog.storage }),
  });
}

export function useUpdateStorageCondition() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: StorageConditionRequest; version: number }) =>
      api.put("/api/v1/storage-conditions/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.catalog.storage }),
  });
}
