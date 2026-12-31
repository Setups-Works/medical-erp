"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { SupplierClaimRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- supplier claims (returns /api/v1/supplier-claims, RET-04)

export const CLAIM_PAGE_SIZE = 25;

/** Filters as the screen holds them (all optional; `q` is searched from 2 letters, dates are yyyy-MM-dd). */
export type ClaimFilter = { status?: string; claimType?: string; supplierId?: string; q?: string; from?: string; to?: string };

/** One page of supplier claims, newest first. The previous page stays on screen while the next loads. */
export function useClaims(filter: ClaimFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.supplierClaims.list(filter, page),
    queryFn: () => api.get("/api/v1/supplier-claims", { query: { ...filter, page, size: CLAIM_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** One claim with its batches (the side drawer). Fetched only while a row is open. */
export const useClaim = (id: string | null) =>
  useQuery({ queryKey: keys.supplierClaims.one(id ?? ""), queryFn: () => api.get("/api/v1/supplier-claims/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id) });

/** Branches the person may use, the claim types, the limits and the statuses (needs returns.claim.manage). */
export const useClaimOptions = (enabled = true) =>
  useQuery({ queryKey: keys.supplierClaims.options, queryFn: () => api.get("/api/v1/supplier-claims/options"), staleTime: 5 * 60_000, enabled });

/**
 * Raises a claim. Never optimistic: it takes a number from the branch's series. `idempotencyKey` is generated once per
 * form so a retry after a dropped connection returns the same claim, not a second one.
 */
export function useCreateClaim() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: SupplierClaimRequest; idempotencyKey: string }) => api.post("/api/v1/supplier-claims", { body, idempotencyKey }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.supplierClaims.all }),
  });
}

/** Changes an open claim under the version the person saw (If-Match). The number, the date and the branch stay. */
export function useUpdateClaim() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, body }: { id: string; version: number; body: SupplierClaimRequest }) => api.put("/api/v1/supplier-claims/{id}", { params: { id }, ifMatch: version, body }),
    // Settled, not success: a stale-version answer means the list is out of date too.
    onSettled: () => qc.invalidateQueries({ queryKey: keys.supplierClaims.all }),
  });
}

export type ClaimAction =
  | { kind: "submit" }
  | { kind: "settle"; creditNoteNo: string; creditNoteDate: string; creditAmount: string }
  | { kind: "reject"; reason: string }
  | { kind: "cancel"; reason: string };

/** Moves a claim along its lifecycle, under the version the person saw (If-Match). */
export function useClaimAction() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, action }: { id: string; version: number; action: ClaimAction }) => {
      const params = { id };
      switch (action.kind) {
        case "submit":
          return api.post("/api/v1/supplier-claims/{id}/submit", { params, ifMatch: version });
        case "settle":
          return api.post("/api/v1/supplier-claims/{id}/settle", { params, ifMatch: version, body: { creditNoteNo: action.creditNoteNo, creditNoteDate: action.creditNoteDate, creditAmount: action.creditAmount } });
        case "reject":
          return api.post("/api/v1/supplier-claims/{id}/reject", { params, ifMatch: version, body: { reason: action.reason } });
        case "cancel":
          return api.post("/api/v1/supplier-claims/{id}/cancel", { params, ifMatch: version, body: { reason: action.reason } });
      }
    },
    // Settled, not success: a stale-version answer means the list is out of date too.
    onSettled: () => qc.invalidateQueries({ queryKey: keys.supplierClaims.all }),
  });
}
