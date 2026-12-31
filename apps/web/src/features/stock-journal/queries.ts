"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { StockJournalNew } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const JOURNAL_PAGE_SIZE = 25;

export const useJournalOptions = () => useQuery({ queryKey: keys.stockJournals.options, queryFn: () => api.get("/api/v1/stock-journals/options"), staleTime: 5 * 60_000 });

export const useJournals = (q: string, page: number, enabled: boolean) =>
  useQuery({
    queryKey: keys.stockJournals.list(q, page),
    queryFn: () => api.get("/api/v1/stock-journals", { query: { q: q || undefined, page, size: JOURNAL_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });

export const useJournal = (id: string) => useQuery({ queryKey: keys.stockJournals.detail(id), queryFn: () => api.get("/api/v1/stock-journals/{id}", { params: { id } }), enabled: Boolean(id) });

/** Stock changes, so inventory reloads too. */
function useReload() {
  const qc = useQueryClient();
  return () => {
    void qc.invalidateQueries({ queryKey: keys.stockJournals.all });
    void qc.invalidateQueries({ queryKey: ["inventory"] });
  };
}

export function usePostJournal() {
  const reload = useReload();
  return useMutation({ mutationFn: ({ body, key }: { body: StockJournalNew; key: string }) => api.post("/api/v1/stock-journals", { body, idempotencyKey: key }), onSuccess: reload });
}

export function useReverseJournal() {
  const reload = useReload();
  return useMutation({ mutationFn: ({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/stock-journals/{id}/reverse", { params: { id }, body: { reason }, ifMatch: version }), onSettled: reload });
}
