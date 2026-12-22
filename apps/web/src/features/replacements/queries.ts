"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- replacements (returns /api/v1/replacements, RET-07)

export const REPLACEMENT_PAGE_SIZE = 25;
export type ReplacementFilter = { status?: string; q?: string; from?: string; to?: string };

export const useReplacements = (filter: ReplacementFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.replacements.list(filter, page), queryFn: () => api.get("/api/v1/replacements", { query: { ...filter, page, size: REPLACEMENT_PAGE_SIZE } }), enabled, placeholderData: keepPreviousData });

export const useReplacement = (id: string | null) =>
  useQuery({ queryKey: keys.replacements.one(id ?? ""), queryFn: () => api.get("/api/v1/replacements/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id) });

export const useReplacementOptions = (enabled = true) => useQuery({ queryKey: keys.replacements.options, queryFn: () => api.get("/api/v1/replacements/options"), staleTime: 5 * 60_000, enabled });

/** A customer's returned lines still free to promise. Short-lived: another person may be promising from the same return. */
export const useReturnLines = (customerId: string) =>
  useQuery({ queryKey: keys.replacements.returnLines(customerId), queryFn: () => api.get("/api/v1/replacements/return-lines", { query: { customerId } }), enabled: Boolean(customerId), staleTime: 0, retry: false });

export const useReplacementInvoices = (id: string | null, enabled: boolean) =>
  useQuery({ queryKey: keys.replacements.invoices(id ?? ""), queryFn: () => api.get("/api/v1/replacements/{id}/invoices", { params: { id: id ?? "" } }), enabled: enabled && Boolean(id), staleTime: 0 });

/** Takes a number from the RPL series; never optimistic. One idempotency key per form. */
export function useCreateReplacement() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: { customerId: string; notes?: string; lines: { returnLineId: string; qty: string }[] }; idempotencyKey: string }) => api.post("/api/v1/replacements", { body, idempotencyKey }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.replacements.all }),
  });
}

/** Every change sends the version the person saw and reloads, even after a refusal: somebody else may have changed it. */
export function useSupplyReplacement() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, invoiceId, lines }: { id: string; version: number; invoiceId: string; lines: { lineId: string; qty: string }[] }) =>
      api.post("/api/v1/replacements/{id}/supplies", { params: { id }, body: { invoiceId, lines }, ifMatch: version }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.replacements.all }),
  });
}

export function useCancelReplacement() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/replacements/{id}/cancel", { params: { id }, body: { reason }, ifMatch: version }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.replacements.all }),
  });
}
