"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- return inspection (returns /api/v1/return-inspections, RET-08)

export const RETURN_INSPECTION_PAGE_SIZE = 25;

/** Filters as the screen holds them (`status` is PENDING, INSPECTED or ALL; `q` is searched from 2 letters). */
export type ReturnInspectionFilter = { status?: string; q?: string };

/** One page of returned lines, with the pending and inspected counts of the whole filtered set. The previous page stays on screen while the next loads. */
export function useReturnInspections(filter: ReturnInspectionFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.returnInspection.list(filter, page),
    queryFn: () => api.get("/api/v1/return-inspections", { query: { ...filter, page, size: RETURN_INSPECTION_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
    retry: false,
  });
}

/** The three results with their labels, the longest note and the statuses: never hard-coded in the screen. */
export const useReturnInspectionOptions = (enabled = true) =>
  useQuery({ queryKey: keys.returnInspection.options, queryFn: () => api.get("/api/v1/return-inspections/options"), staleTime: 5 * 60_000, enabled, retry: false });

/**
 * Records or changes the result of one line, under the version the person saw (If-Match). Never optimistic: the API
 * decides. Settled, not success: a stale-version answer means the list is out of date too.
 */
export function useRecordInspection() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ lineId, version, result, note }: { lineId: string; version: number; result: string; note: string }) =>
      api.post("/api/v1/return-inspections/lines/{lineId}", { params: { lineId }, ifMatch: version, body: { result, note: note.trim() === "" ? undefined : note.trim() } }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.returnInspection.all }),
  });
}
