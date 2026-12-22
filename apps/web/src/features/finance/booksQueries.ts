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

/** The cash book (book CASH) or bank book (BANK), day by day (ACC-06); an empty ledgerId is every ledger of the book. */
export const useCashBook = (book: string, ledgerId: string, from: string, to: string) =>
  useQuery({
    queryKey: keys.books.cashBook(book, ledgerId, from, to),
    queryFn: () => api.get("/api/v1/accounting/cash-book", { query: { book, ledgerId: ledgerId || undefined, from: from || undefined, to: to || undefined } }),
    placeholderData: keepPreviousData,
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
