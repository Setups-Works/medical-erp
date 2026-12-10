"use client";

import { useEffect } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

const centreKey = keys.reports.centre;

/** The reports this person may open, their favourites, recent reports and saved filters (RPT-13). Any signed-in person. */
export const useReportCentre = () => useQuery({ queryKey: centreKey, queryFn: () => api.get("/api/v1/report-centre") });

export function useSetFavourite() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ code, on }: { code: string; on: boolean }) =>
      on ? api.put("/api/v1/report-centre/favourites/{code}", { params: { code } }) : api.delete("/api/v1/report-centre/favourites/{code}", { params: { code } }),
    onSettled: () => qc.invalidateQueries({ queryKey: centreKey }),
  });
}

export type SavedFilterInput = { reportCode: string; name: string; from: string | null; to: string | null; search: string | null };

export function useSaveFilter() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (b: SavedFilterInput) => api.post("/api/v1/report-centre/saved-filters", { body: { ...b, from: b.from ?? undefined, to: b.to ?? undefined, search: b.search ?? undefined } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: centreKey }),
  });
}

export function useDeleteFilter() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api.delete("/api/v1/report-centre/saved-filters/{id}", { params: { id } }),
    onSettled: () => qc.invalidateQueries({ queryKey: centreKey }),
  });
}

/**
 * Tells the Reports centre this report was opened (its "Recent" list). Fire-and-forget: a failure never bothers the
 * person reading the report. Call it once from each report screen with the report's catalogue code.
 */
export function useNoteReportOpened(code: string) {
  const qc = useQueryClient();
  const note = useMutation({ mutationFn: () => api.post("/api/v1/report-centre/recent/{code}", { params: { code } }), onSettled: () => qc.invalidateQueries({ queryKey: centreKey }) });
  useEffect(() => {
    note.mutate();
    // once per visit to the report
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [code]);
}
