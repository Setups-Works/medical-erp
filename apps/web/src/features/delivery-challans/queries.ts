"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { DeliveryChallanDispatchRequest, DeliveryChallanInvoiceRequest, DeliveryChallanRequest } from "@marunthagam/api-client";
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

/** What one invoice for these challans would hold: the quantities sent, split over batches, and the other challans of the order that can join. */
export const useChallanInvoicePlan = (id: string, challanIds: string[]) =>
  useQuery({
    queryKey: keys.challans.invoicePlan(id, challanIds),
    queryFn: () => api.get("/api/v1/delivery-challans/{id}/invoice-plan", { params: { id }, query: { challanIds } }),
    placeholderData: keepPreviousData,
    retry: false,
  });

/** Raises and posts the invoice: stock leaves, so everything that shows stock, orders or challans reloads, also after a refusal. */
export function useInvoiceChallans() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, key }: { body: DeliveryChallanInvoiceRequest; key: string }) => api.post("/api/v1/delivery-challans/invoice", { body, idempotencyKey: key }),
    onSettled: () => {
      void qc.invalidateQueries({ queryKey: keys.challans.all });
      void qc.invalidateQueries({ queryKey: keys.salesOrders.all });
      void qc.invalidateQueries({ queryKey: keys.sales.all });
      void qc.invalidateQueries({ queryKey: ["inventory"] });
      void qc.invalidateQueries({ queryKey: ["stock-reservations"] });
    },
  });
}

// ---------------------------------------------------------------- cases (parcels) and the POD register (WHS-20)

/** The cases of a challan with what is in each, and what is not in a case yet (the packing slip data). Fetched while the drawer is open. */
export const useChallanParcels = (id: string | null) =>
  useQuery({ queryKey: keys.challans.parcels(id ?? ""), queryFn: () => api.get("/api/v1/delivery-challans/{id}/parcels", { params: { id: id ?? "" } }), enabled: Boolean(id) });

export type CaseBody = { weightKg?: string; note?: string; lines: { lineNo: number; qty: string }[] };

/** Replaces the cases of a packed challan under If-Match; the challan version moves, so every challan view reloads. */
export const useSetChallanParcels = () => useChallanAction<{ cases: CaseBody[] }>(({ id, version, cases }) => api.put("/api/v1/delivery-challans/{id}/parcels", { params: { id }, body: { cases }, ifMatch: version }));

export const POD_PAGE_SIZE = 25;
export type PodFilter = { state?: string; from?: string; to?: string };

/** The delivery acknowledgement register: dispatched challans, awaiting or delivered. */
export const usePodReport = (filter: PodFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.challans.pod(filter, page), queryFn: () => api.get("/api/v1/delivery-challans/pod-report", { query: { ...filter, page, size: POD_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });

export const TRACK_PAGE_SIZE = 25;
export type TrackFilter = { stage?: string; lateOnly?: boolean; q?: string };

/** Shipment tracking: where each live challan stands and how long it has waited (open stages by default). */
export const useShipments = (filter: TrackFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.challans.tracking(filter, page), queryFn: () => api.get("/api/v1/delivery-challans/tracking", { query: { ...filter, page, size: TRACK_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });
