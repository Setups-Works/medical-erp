"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import type { CreditStatus } from "./utils";

// ---------------------------------------------------------------- customer credit limit (/api/v1/credit/customers, PTY-07)

export const CREDIT_PAGE_SIZE = 25;

/** Filters as the screen holds them: search text and status (undefined = all). */
export type CreditFilter = { q?: string; status?: CreditStatus };

/** One page of customers with their credit figures. The previous page stays on screen while the next loads. */
export function useCreditList(filter: CreditFilter, page: number) {
  return useQuery({
    queryKey: keys.credit.list(filter, page),
    queryFn: () => api.get("/api/v1/credit/customers", { query: { ...filter, page, size: CREDIT_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
  });
}

export type CreditTermsBody = { creditLimit: string; creditDays?: number; maxOpenBills?: number; maxBillAgeDays?: number; reason: string };

/** Change the limit and days; `version` (the row's) goes as If-Match so a concurrent change is refused. */
export function useSetCreditTerms() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, body }: { id: string; version: number; body: CreditTermsBody }) =>
      api.put("/api/v1/credit/customers/{id}/terms", { params: { id }, body, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.credit.all }),
  });
}

/** Where a customer stands against their credit rules, for the billing screens. */
export const useCreditStanding = (id: string) =>
  useQuery({ queryKey: keys.credit.standing(id), queryFn: () => api.get("/api/v1/credit/customers/{id}/standing", { params: { id } }), enabled: Boolean(id), retry: false });

/** Newest first: limit and days changes with the reason, overrides granted, taken back and used. */
export const useCreditHistory = (id: string, enabled: boolean) =>
  useQuery({ queryKey: keys.credit.history(id), queryFn: () => api.get("/api/v1/credit/customers/{id}/history", { params: { id } }), enabled: enabled && Boolean(id) });

export const useCreditOverrides = (id: string, enabled: boolean) =>
  useQuery({ queryKey: keys.credit.overrides(id), queryFn: () => api.get("/api/v1/credit/customers/{id}/overrides", { params: { id } }), enabled: enabled && Boolean(id) });

export type CreditOverrideBody = { amount: string; validUntil: string; reason: string };

export function useGrantCreditOverride() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body }: { id: string; body: CreditOverrideBody }) => api.post("/api/v1/credit/customers/{id}/overrides", { params: { id }, body }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.credit.all }),
  });
}

export function useRevokeCreditOverride() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, overrideId }: { id: string; overrideId: string }) => api.post("/api/v1/credit/customers/{id}/overrides/{overrideId}/revoke", { params: { id, overrideId } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.credit.all }),
  });
}

/** Asks a manager to allow one bill above the limit (PLT-19); the grant happens when the request is approved in the approval inbox. */
export function useAskCreditOverride() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, amount, note }: { id: string; amount: string; note: string }) => api.post("/api/v1/credit/customers/{id}/override-requests", { params: { id }, body: { amount, note } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["approvals"] }),
  });
}
