"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import { BULK_PAGE_SIZE, type BulkPreviewRequest } from "./bulk";

// Kept under the catalog key so the medicine list reloads together with them after an update is applied.
const bulkKeys = {
  all: [...keys.catalog.all, "bulk"] as const,
  list: (status: string | undefined, page: number) => [...keys.catalog.all, "bulk", "list", status ?? "ALL", page] as const,
};

/** Recent updates, newest first. Needs catalog.bulk.update. */
export function useBulkJobs(status: string | undefined, page: number, enabled = true) {
  return useQuery({
    queryKey: bulkKeys.list(status, page),
    queryFn: () => api.get("/api/v1/bulk-updates", { query: { status: status as "PENDING_APPROVAL" | "APPLIED" | "REJECTED" | undefined, page, size: BULK_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** What would change (writes nothing). Not cached: a preview belongs to one click. */
export const usePreviewBulk = () => useMutation({ mutationFn: (body: BulkPreviewRequest) => api.post("/api/v1/bulk-updates/preview", { body }) });

/** Starts the update. `expectedCount` is the previewed count: the API refuses (409) if the selection moved since. */
export function useStartBulk() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ request, expectedCount }: { request: BulkPreviewRequest; expectedCount: number }) => api.post("/api/v1/bulk-updates", { body: { ...request, expectedCount } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.catalog.all, predicate: (q) => q.queryKey[1] !== "detail" }),
  });
}

/** Approve under the job's version (If-Match); a changed job is a 409. The medicines change, so the list reloads too. */
export function useApproveBulk() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version }: { id: string; version: number }) => api.post("/api/v1/bulk-updates/{id}/approve", { params: { id }, ifMatch: version }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.catalog.all, predicate: (q) => q.queryKey[1] !== "detail" }),
  });
}

export function useRejectBulk() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, reason }: { id: string; version: number; reason?: string }) =>
      api.post("/api/v1/bulk-updates/{id}/reject", { params: { id }, ifMatch: version, body: { reason: reason?.trim() || undefined } }),
    onSettled: () => qc.invalidateQueries({ queryKey: bulkKeys.all }),
  });
}
