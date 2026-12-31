"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- sales credit notes (returns /api/v1/sales-credit-notes, RET-02)

export const SALES_CREDIT_NOTE_PAGE_SIZE = 25;

/** Filters as the screen holds them (all optional; `q` is searched from 2 letters, dates are yyyy-MM-dd). */
export type SalesCreditNoteFilter = { q?: string; status?: string; settleMode?: string; from?: string; to?: string };

/** One page of credit notes, newest first, with the figures of the whole filtered set. The previous page stays on screen while the next loads. */
export function useSalesCreditNotes(filter: SalesCreditNoteFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.sales.creditNotes(filter, page),
    queryFn: () => api.get("/api/v1/sales-credit-notes", { query: { ...filter, page, size: SALES_CREDIT_NOTE_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
    retry: false,
  });
}

/** One credit note (the side drawer). Fetched only while a row is open. */
export const useSalesCreditNote = (id: string | null) =>
  useQuery({ queryKey: keys.sales.creditNoteDetail(id ?? ""), queryFn: () => api.get("/api/v1/sales-credit-notes/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id), retry: false });

/** The statuses and settlements for the filters: never hard-coded in the screen. */
export const useSalesCreditNoteOptions = (enabled = true) =>
  useQuery({ queryKey: keys.sales.creditNoteOptions, queryFn: () => api.get("/api/v1/sales-credit-notes/options"), staleTime: 5 * 60_000, enabled });

/** Everything the paper shows, with how often it was printed. */
export const useCreditNotePrint = (id: string, enabled = true) =>
  useQuery({ queryKey: keys.sales.creditNotePrint(id), queryFn: () => api.get("/api/v1/sales-credit-notes/{id}/print", { params: { id } }), enabled: Boolean(id) && enabled, retry: false });

/** Records one print and returns its copy number (1 = original). A retry with the same key never counts a second copy. */
export function usePrintCreditNote(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (idempotencyKey: string) => api.post("/api/v1/sales-credit-notes/{id}/prints", { params: { id }, idempotencyKey }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.sales.creditNotePrint(id) }),
  });
}
