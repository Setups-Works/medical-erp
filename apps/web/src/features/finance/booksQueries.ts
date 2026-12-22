"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { LedgerRequest } from "@meno/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- the books (ACC-03, ACC-06, ACC-08)

export const useLedgers = (kind: string, q: string, asOn: string) =>
  useQuery({
    queryKey: keys.books.ledgers(kind, q, asOn),
    queryFn: () => api.get("/api/v1/accounting/ledgers", { query: { kind: kind || undefined, q: q || undefined, asOn: asOn || undefined } }),
    placeholderData: keepPreviousData,
  });

export function useAddLedger() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: LedgerRequest) => api.post("/api/v1/accounting/ledgers", { body }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.books.all }),
  });
}

export const useLedgerBook = (id: string, from: string, to: string) =>
  useQuery({
    queryKey: keys.books.book(id, from, to),
    queryFn: () => api.get("/api/v1/accounting/ledgers/{id}/entries", { params: { id }, query: { from: from || undefined, to: to || undefined } }),
    enabled: id !== "",
  });

export const useTrialBalance = (asOn: string) =>
  useQuery({ queryKey: keys.books.trial(asOn), queryFn: () => api.get("/api/v1/accounting/trial-balance", { query: { asOn: asOn || undefined } }) });

/** One voucher with all its lines, for the drill-down from a ledger entry. Fetched only while the sheet is open. */
export const useVoucher = (id: string | null) =>
  useQuery({ queryKey: keys.books.voucher(id ?? ""), queryFn: () => api.get("/api/v1/accounting/vouchers/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id) });
