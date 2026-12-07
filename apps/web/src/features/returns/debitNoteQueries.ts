"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- supplier debit notes (returns /api/v1/purchase-debit-notes, RET-03)

export const DEBIT_NOTE_PAGE_SIZE = 25;

/** Filters as the screen holds them (all optional; `q` is searched from 2 letters, dates are yyyy-MM-dd). */
export type DebitNoteFilter = { status?: string; q?: string; from?: string; to?: string };

/** One page of debit notes, newest first. The previous page stays on screen while the next loads. */
export function useDebitNotes(filter: DebitNoteFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.purchase.debitNotes(filter, page),
    queryFn: () => api.get("/api/v1/purchase-debit-notes", { query: { ...filter, page, size: DEBIT_NOTE_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** One debit note (the side drawer). Fetched only while a row is open. */
export const useDebitNote = (id: string | null) =>
  useQuery({ queryKey: keys.purchase.debitNote(id ?? ""), queryFn: () => api.get("/api/v1/purchase-debit-notes/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id) });

/** The statuses for the filter. */
export const useDebitNoteOptions = (enabled = true) =>
  useQuery({ queryKey: keys.purchase.debitNoteOptions, queryFn: () => api.get("/api/v1/purchase-debit-notes/options"), staleTime: 5 * 60_000, enabled });
