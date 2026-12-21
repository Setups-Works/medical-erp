"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const RESERVATION_PAGE_SIZE = 25;
export type ReservationFilter = { status?: string; sourceType?: string; branchId?: string; q?: string };
export type AvailabilityFilter = { branchId?: string; q?: string };

export const useReservationOptions = () => useQuery({ queryKey: keys.reservations.options, queryFn: () => api.get("/api/v1/stock-reservations/options"), staleTime: 5 * 60_000 });

export const useReservations = (filter: ReservationFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.reservations.list(filter, page), queryFn: () => api.get("/api/v1/stock-reservations", { query: { ...filter, page, size: RESERVATION_PAGE_SIZE } }), enabled, placeholderData: keepPreviousData });

export const useAvailability = (filter: AvailabilityFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.reservations.availability(filter, page), queryFn: () => api.get("/api/v1/stock-reservations/availability", { query: { ...filter, page, size: RESERVATION_PAGE_SIZE } }), enabled, placeholderData: keepPreviousData });

/** What one medicine has on hand, reserved and available at a branch; asked for once both are chosen. */
export const useAvailabilityOf = (branchId: string, itemId: string) =>
  useQuery({ queryKey: keys.reservations.availabilityOf(branchId, itemId), queryFn: () => api.get("/api/v1/stock-reservations/availability/{itemId}", { params: { itemId }, query: { branchId } }), enabled: Boolean(branchId && itemId) });

function useReload() {
  const qc = useQueryClient();
  return () => void qc.invalidateQueries({ queryKey: keys.reservations.all });
}

export function useReserve() {
  const reload = useReload();
  return useMutation({ mutationFn: ({ body, key }: { body: { branchId: string; itemId: string; qty: string; reference?: string; expiresOn?: string }; key: string }) => api.post("/api/v1/stock-reservations", { body, idempotencyKey: key }), onSuccess: reload });
}

export function useReleaseReservation() {
  const reload = useReload();
  return useMutation({ mutationFn: ({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/stock-reservations/{id}/release", { params: { id }, body: { reason }, ifMatch: version }), onSettled: reload });
}
