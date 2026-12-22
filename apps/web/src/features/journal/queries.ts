"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- journal, contra, receipt and payment vouchers (ACX-01)

export const JOURNAL_PAGE_SIZE = 25;
export type JournalFilter = { kind?: string; status?: string; q?: string; from?: string; to?: string };

export const useJournalOptions = (enabled = true) => useQuery({ queryKey: keys.journal.options, queryFn: () => api.get("/api/v1/accounting/journal/options"), enabled });
export const useJournalTemplates = (enabled = true) => useQuery({ queryKey: keys.journal.templates, queryFn: () => api.get("/api/v1/accounting/journal/templates"), enabled });
export const useJournalList = (filter: JournalFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.journal.list(filter, page), queryFn: () => api.get("/api/v1/accounting/journal", { query: { ...filter, page, size: JOURNAL_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });
export const useJournalVoucher = (id: string | null) => useQuery({ queryKey: keys.journal.one(id ?? ""), queryFn: () => api.get("/api/v1/accounting/journal/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id) });

function useWrite<T>(fn: (v: T) => Promise<unknown>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.journal.all }); void qc.invalidateQueries({ queryKey: keys.books.all }); } });
}

type Body = { id: string; branchId?: string; kind: string; date: string; narration: string; reference?: string; lines: { ledgerId: string; side: string; amount: string }[] };
/** The id is made once per form, so a double click or a retry never posts two vouchers. */
export const usePostJournal = () => useWrite((body: Body) => api.post("/api/v1/accounting/journal", { body }));
export const useReverseJournal = () => useWrite(({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/accounting/journal/{id}/reverse", { params: { id }, body: { reason }, ifMatch: version }));
export const useSaveTemplate = () =>
  useWrite(({ id, version, body }: { id?: string; version?: number; body: { kind?: string; name: string; text: string; active?: boolean } }) =>
    id ? api.put("/api/v1/accounting/journal/templates/{id}", { params: { id }, body, ifMatch: version ?? 0 }) : api.post("/api/v1/accounting/journal/templates", { body }));
