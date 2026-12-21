"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { DeliveryChallanDispatchRequest, DeliveryChallanRequest } from "@meno/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- delivery challans (sales /api/v1/delivery-challans, DOC-01, WHS-05, WHS-20)

export const CHALLAN_PAGE_SIZE = 25;

/** Filters as the screen holds them (all optional; `q` is searched from 2 letters, dates are yyyy-MM-dd). */
export type ChallanFilter = { status?: string; customerId?: string; branchId?: string; orderId?: string; q?: string; from?: string; to?: string };

/** One page of challans, newest first. The previous page stays on screen while the next loads. */
export function useChallans(filter: ChallanFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.challans.list(filter, page),
    queryFn: () => api.get("/api/v1/delivery-challans", { query: { ...filter, page, size: CHALLAN_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** One challan with its lines (the side drawer). Fetched only while a row is open. */
export const useChallan = (id: string | null) =>
  useQuery({ queryKey: keys.challans.one(id ?? ""), queryFn: () => api.get("/api/v1/delivery-challans/{id}", { params: { id: id ?? "" } }), enabled: Boolean(id) });

/** Branches, limits and statuses (needs sales.challan.manage). */
export const useChallanOptions = (enabled = true) =>
  useQuery({ queryKey: keys.challans.options, queryFn: () => api.get("/api/v1/delivery-challans/options"), staleTime: 5 * 60_000, enabled });

/** What is left to pack on a confirmed order, line by line. Never cached long: another person may be packing it too. */
export const useChallanPending = (orderId: string) =>
  useQuery({ queryKey: keys.challans.pending(orderId), queryFn: () => api.get("/api/v1/delivery-challans/pending/{orderId}", { params: { orderId } }), enabled: Boolean(orderId), retry: false });

/** Creates a challan. Never optimistic (it takes a number from the DC series); one idempotency key per form. */
export function useCreateChallan() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: DeliveryChallanRequest; idempotencyKey: string }) => api.post("/api/v1/delivery-challans", { body, idempotencyKey }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.challans.all }),
  });
}

/** Every state change sends the version the person saw (If-Match) and reloads the lists even on a stale answer. */
function useChallanAction<T>(send: (vars: T & { id: string; version: number }) => Promise<unknown>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: send, onSettled: () => qc.invalidateQueries({ queryKey: keys.challans.all }) });
}

export const useDispatchChallan = () =>
  useChallanAction<{ body: DeliveryChallanDispatchRequest }>(({ id, version, body }) => api.post("/api/v1/delivery-challans/{id}/dispatch", { params: { id }, body, ifMatch: version }));
export const useUpdateChallanLr = () =>
  useChallanAction<{ body: { lrNo: string; lrDate?: string } }>(({ id, version, body }) => api.post("/api/v1/delivery-challans/{id}/lr", { params: { id }, body, ifMatch: version }));
export const useDeliverChallan = () =>
  useChallanAction<{ body: { receivedBy: string } }>(({ id, version, body }) => api.post("/api/v1/delivery-challans/{id}/deliver", { params: { id }, body, ifMatch: version }));
export const useCancelChallan = () =>
  useChallanAction<{ body: { reason: string } }>(({ id, version, body }) => api.post("/api/v1/delivery-challans/{id}/cancel", { params: { id }, body, ifMatch: version }));
