"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { LedgerRequest } from "@marunthagam/api-client";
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

// ---------------------------------------------------------------- posting rules (ACX-17)

export const usePostingRules = (enabled = true) => useQuery({ queryKey: keys.books.postingRules, queryFn: () => api.get("/api/v1/accounting/posting-rules"), enabled });

function usePostingWrite<T>(fn: (v: T) => Promise<unknown>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSuccess: () => qc.invalidateQueries({ queryKey: keys.books.postingRules }) });
}

export const useAddPostingRule = () =>
  usePostingWrite((body: { event: string; role: string; ledgerCode: string; effectiveFrom: string }) => api.post("/api/v1/accounting/posting-rules", { body }));
export const useRemovePostingRule = () => usePostingWrite((id: string) => api.delete("/api/v1/accounting/posting-rules/{id}", { params: { id } }));

// ---------------------------------------------------------------- cash book, bank book, day book (ACC-06)

/** The cash book (kind CASH) or the bank book (BANK): receipts and payments with a running balance between two days. */
export const useMoneyBook = (kind: "CASH" | "BANK", from: string, to: string, enabled = true) =>
  useQuery({
    queryKey: keys.books.moneyBook(kind, from, to),
    queryFn: () => api.get(kind === "CASH" ? "/api/v1/accounting/cash-book" : "/api/v1/accounting/bank-book", { query: { from: from || undefined, to: to || undefined } }),
    enabled,
  });

export const DAY_BOOK_PAGE_SIZE = 25;
export const useDayBook = (from: string, to: string, type: string, page: number, enabled = true) =>
  useQuery({
    queryKey: keys.books.dayBook(from, to, type, page),
    queryFn: () => api.get("/api/v1/accounting/day-book", { query: { from: from || undefined, to: to || undefined, type: type || undefined, page, size: DAY_BOOK_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });

// ---------------------------------------------------------------- bank dashboard (ACX-08)

export const useBankDashboard = () => useQuery({ queryKey: keys.books.bankDashboard, queryFn: () => api.get("/api/v1/accounting/bank-dashboard") });

export const BANK_ENTRY_PAGE_SIZE = 25;
export const useBankEntries = (ledgerId: string, cleared: boolean, page: number) =>
  useQuery({
    queryKey: keys.books.bankEntries(ledgerId, cleared, page),
    queryFn: () => api.get("/api/v1/accounting/bank-entries", { query: { ledgerId: ledgerId || undefined, cleared, page, size: BANK_ENTRY_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });

/** Marks entries as cleared on a day, or takes the mark back when there is no day. */
export function useMarkBankEntries() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ entryIds, clearedOn }: { entryIds: string[]; clearedOn?: string }) =>
      clearedOn ? api.post("/api/v1/accounting/bank-entries/clear", { body: { entryIds, clearedOn } }) : api.post("/api/v1/accounting/bank-entries/unclear", { body: { entryIds } }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.books.all }),
  });
}
