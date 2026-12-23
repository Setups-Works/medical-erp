"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- stock destruction register (CMP-14)

export const DESTRUCTION_PAGE_SIZE = 25;
export type DestructionFilter = { status?: string; q?: string; from?: string; to?: string };

export const useDestructionOptions = (enabled = true) => useQuery({ queryKey: keys.destruction.options, queryFn: () => api.get("/api/v1/stock-destructions/options"), enabled });
export const useDestructionCandidates = (q: string, enabled = true) => useQuery({ queryKey: keys.destruction.candidates(q), queryFn: () => api.get("/api/v1/stock-destructions/candidates", { query: { q: q || undefined } }), enabled });
export const useDestructionList = (filter: DestructionFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.destruction.list(filter, page), queryFn: () => api.get("/api/v1/stock-destructions", { query: { ...filter, page, size: DESTRUCTION_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });
export const useDestruction = (id: string | null) => useQuery({ queryKey: keys.destruction.one(id ?? ""), queryFn: () => api.get("/api/v1/stock-destructions/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id) });

function useWrite<T>(fn: (v: T) => Promise<unknown>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.destruction.all }); } });
}

type Body = { adjustmentId: string; destroyedOn: string; reasonCode: string; methodCode: string; location: string; agency?: string; notes?: string; lines: { adjustmentLineId: string; qty: string }[]; witnesses: { name: string; designation?: string }[] };
/** The Idempotency-Key is made once per form, so a double click or a retry records one destruction, not two. */
export const useRecordDestruction = () => useWrite(({ body, key }: { body: Body; key: string }) => api.post("/api/v1/stock-destructions", { body, idempotencyKey: key }));
export const useCancelDestruction = () => useWrite(({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/stock-destructions/{id}/cancel", { params: { id }, body: { reason }, ifMatch: version }));
