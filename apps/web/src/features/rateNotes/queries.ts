"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- rate-difference notes (ACC-15)

export const RATE_NOTE_PAGE_SIZE = 25;
export type RateNoteFilter = { side?: string; status?: string; q?: string };

export const useRateNoteOptions = (enabled = true) => useQuery({ queryKey: keys.rateNotes.options, queryFn: () => api.get("/api/v1/rate-notes/options"), staleTime: 5 * 60_000, enabled });
export const useRateNotes = (filter: RateNoteFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.rateNotes.list(filter, page), queryFn: () => api.get("/api/v1/rate-notes", { query: { ...filter, page, size: RATE_NOTE_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });
export const useRateNote = (side: string, id: string | null) =>
  useQuery({ queryKey: keys.rateNotes.one(side, id ?? ""), queryFn: () => api.get("/api/v1/rate-notes/{side}/{id}", { params: { side, id: id ?? "" } }), enabled: Boolean(id) });
/** Posted invoices matching a number or a name (2+ letters), with their GST rates and the room left at each. */
export const useRateNoteInvoices = (side: string, q: string, enabled = true) =>
  useQuery({ queryKey: keys.rateNotes.invoices(side, q), queryFn: () => api.get("/api/v1/rate-notes/invoices", { query: { side, q: q || undefined } }), enabled, placeholderData: keepPreviousData });

function useWrite<T>(fn: (v: T) => Promise<unknown>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => qc.invalidateQueries({ queryKey: keys.rateNotes.all }) });
}

export const useCreateRateNote = () =>
  useWrite(({ body, idempotencyKey }: { body: { side: string; invoiceId: string; notes: string; settleMode?: string; lines: { gstRate: string; taxable: string }[] }; idempotencyKey: string }) => api.post("/api/v1/rate-notes", { body, idempotencyKey }));
export const useCancelRateNote = () =>
  useWrite(({ side, id, version, reason }: { side: string; id: string; version: number; reason: string }) => api.post("/api/v1/rate-notes/{side}/{id}/cancel", { params: { side, id }, body: { reason }, ifMatch: version }));
