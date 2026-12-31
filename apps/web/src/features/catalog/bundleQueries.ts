"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { isApiError, type BundleUpdateRequest, type NewBundleRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// Bundles / kits (CAT-26): catalog /api/v1/item-bundles. Master only: nothing sells or stocks a bundle yet.

export const BUNDLE_PAGE_SIZE = 25;
export type BundleFilter = { q?: string; active?: boolean };

/** The fewest and most medicines a bundle may have: server configuration, never a number in the screen. */
export const useBundleOptions = (enabled = true) =>
  useQuery({ queryKey: keys.catalog.bundleOptions, queryFn: () => api.get("/api/v1/item-bundles/options"), staleTime: 5 * 60_000, enabled });

/** One page of bundles with the active / inactive counts for the search (whatever the active filter). */
export function useBundles(filter: BundleFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.catalog.bundles(filter, page),
    queryFn: () => api.get("/api/v1/item-bundles", { query: { ...filter, page, size: BUNDLE_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

function useBundleReload() {
  const qc = useQueryClient();
  return () => qc.invalidateQueries({ queryKey: ["catalog", "bundles"] });
}

/** One Idempotency-Key per open form, so a retry after a dropped connection never adds the bundle twice. */
export function useCreateBundle() {
  const done = useBundleReload();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: NewBundleRequest; idempotencyKey: string }) => api.post("/api/v1/item-bundles", { body, idempotencyKey }),
    onSuccess: done,
  });
}

export function useUpdateBundle() {
  const done = useBundleReload();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: BundleUpdateRequest; version: number }) => api.put("/api/v1/item-bundles/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: done,
    // Someone else saved first: reload so the list shows what they did.
    onError: (e) => (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT" ? done() : undefined),
  });
}
