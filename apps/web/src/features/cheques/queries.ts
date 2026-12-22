"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- cheque management (ACC-16)

export const CHEQUE_PAGE_SIZE = 25;
export type RegisterFilter = { status?: string; bookId?: string; q?: string; from?: string; to?: string };

export const useChequeOptions = (enabled = true) => useQuery({ queryKey: keys.cheques.options, queryFn: () => api.get("/api/v1/cheque-options"), staleTime: 5 * 60_000, enabled });
export const useChequeFormats = (enabled = true) => useQuery({ queryKey: keys.cheques.formats, queryFn: () => api.get("/api/v1/cheque-formats"), enabled });
export const useChequeBooks = (status: string, enabled = true) => useQuery({ queryKey: keys.cheques.books(status), queryFn: () => api.get("/api/v1/cheque-books", { query: { status: status || undefined } }), enabled });
export const useChequeBook = (id: string | null) => useQuery({ queryKey: keys.cheques.book(id ?? ""), queryFn: () => api.get("/api/v1/cheque-books/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id) });
export const useChequeRegister = (filter: RegisterFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.cheques.register(filter, page), queryFn: () => api.get("/api/v1/cheques", { query: { ...filter, page, size: CHEQUE_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });
/** What printing a cheque needs; fetched when the person asks to print. */
export const useChequePrint = (id: string | null) => useQuery({ queryKey: keys.cheques.print(id ?? ""), queryFn: () => api.get("/api/v1/cheque-leaves/{id}/print", { params: { id: id ?? "" } }), enabled: Boolean(id) });

function useWrite<T, R = unknown>(fn: (v: T) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => qc.invalidateQueries({ queryKey: keys.cheques.all }) });
}

type FormatBody = { name: string; widthMm: string; heightMm: string; dateX: string; dateY: string; payeeX: string; payeeY: string; wordsX: string; wordsY: string; amountX: string; amountY: string; crossingX: string; crossingY: string; dateFormat: string; active?: boolean };
export const useSaveChequeFormat = () =>
  useWrite(({ id, version, body }: { id?: string; version?: number; body: FormatBody }) =>
    id ? api.put("/api/v1/cheque-formats/{id}", { params: { id }, body, ifMatch: version ?? 0 }) : api.post("/api/v1/cheque-formats", { body }));
export const useAddChequeBook = () => useWrite((body: { bankAccountId: string; formatId: string; fromNo: number; toNo: number }) => api.post("/api/v1/cheque-books", { body }));
export const useCloseChequeBook = () => useWrite(({ id, version }: { id: string; version: number }) => api.post("/api/v1/cheque-books/{id}/close", { params: { id }, ifMatch: version }));
export const useIssueCheque = () =>
  useWrite(({ bookId, body, idempotencyKey }: { bookId: string; body: { leafNo?: number; payee: string; amount: string; chequeDate: string; memo?: string }; idempotencyKey: string }) =>
    api.post("/api/v1/cheque-books/{id}/issue", { params: { id: bookId }, body, idempotencyKey }));
export const useClearCheque = () => useWrite(({ id, version }: { id: string; version: number }) => api.post("/api/v1/cheque-leaves/{id}/clear", { params: { id }, ifMatch: version }));
export const useCancelCheque = () => useWrite(({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/cheque-leaves/{id}/cancel", { params: { id }, body: { reason }, ifMatch: version }));
export const useVoidChequeLeaf = () => useWrite(({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/cheque-leaves/{id}/void", { params: { id }, body: { reason }, ifMatch: version }));
