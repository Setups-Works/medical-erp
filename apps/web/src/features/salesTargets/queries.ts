"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { SalesTargetCreateRequest, SalesTargetUpdateRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import type { TargetScope } from "./utils";

// ---------------------------------------------------------------- sales targets (sales /api/v1/sales-targets, WHS-22)

export const TARGET_PAGE_SIZE = 25;
export type TargetFilter = { from?: string; to?: string; scope?: TargetScope; q?: string };

export const useSalesTargets = (filter: TargetFilter, page: number, enabled: boolean) =>
  useQuery({ queryKey: keys.salesTargets.list(filter, page), queryFn: () => api.get("/api/v1/sales-targets", { query: { ...filter, page, size: TARGET_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });

export const useTargetLeaderboard = (from: string | undefined, to: string | undefined, enabled: boolean) =>
  useQuery({ queryKey: keys.salesTargets.leaderboard(from, to), queryFn: () => api.get("/api/v1/sales-targets/leaderboard", { query: { from, to } }), placeholderData: keepPreviousData, enabled });

/** Active salesmen, branches and the areas customers are in. */
export const useTargetOptions = (enabled: boolean) => useQuery({ queryKey: keys.salesTargets.options, queryFn: () => api.get("/api/v1/sales-targets/options"), enabled });

function useTargetWrite<T>(mutationFn: (input: T) => Promise<unknown>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn, onSettled: () => qc.invalidateQueries({ queryKey: keys.salesTargets.all }) });
}

export const useCreateTarget = () => useTargetWrite((body: SalesTargetCreateRequest) => api.post("/api/v1/sales-targets", { body }));

/** `version` goes as If-Match so a change made meanwhile by someone else is refused. */
export const useUpdateTarget = () =>
  useTargetWrite(({ id, version, body }: { id: string; version: number; body: SalesTargetUpdateRequest }) => api.put("/api/v1/sales-targets/{id}", { params: { id }, body, ifMatch: version }));

export const useDeleteTarget = () => useTargetWrite(({ id, version }: { id: string; version: number }) => api.delete("/api/v1/sales-targets/{id}", { params: { id }, ifMatch: version }));
