"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const SHIFT_PAGE_SIZE = 25;
export type ShiftFilter = { status?: string; branchId?: string };

export const useShiftOptions = () => useQuery({ queryKey: keys.cashShifts.options, queryFn: () => api.get("/api/v1/sales/cash-shifts/options"), staleTime: 5 * 60_000 });

/** The open shift of a branch with live figures; null when none is open (the API answers 204). */
export const useCurrentShift = (branchId: string) =>
  useQuery({ queryKey: keys.cashShifts.current(branchId), queryFn: async () => (await api.get("/api/v1/sales/cash-shifts/current", { query: { branchId } })) ?? null, enabled: Boolean(branchId), refetchInterval: 60_000 });

export const useShifts = (filter: ShiftFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.cashShifts.list(filter, page), queryFn: () => api.get("/api/v1/sales/cash-shifts", { query: { ...filter, page, size: SHIFT_PAGE_SIZE } }), enabled, placeholderData: keepPreviousData });

export const useShift = (id: string) => useQuery({ queryKey: keys.cashShifts.detail(id), queryFn: () => api.get("/api/v1/sales/cash-shifts/{id}", { params: { id } }), enabled: Boolean(id) });

function useReload() {
  const qc = useQueryClient();
  return () => void qc.invalidateQueries({ queryKey: keys.cashShifts.all });
}

export function useOpenShift() {
  const reload = useReload();
  return useMutation({ mutationFn: ({ branchId, openingFloat, key }: { branchId: string; openingFloat: string; key: string }) => api.post("/api/v1/sales/cash-shifts", { body: { branchId, openingFloat }, idempotencyKey: key }), onSuccess: reload });
}

export function useCloseShift() {
  const reload = useReload();
  return useMutation({
    mutationFn: ({ id, version, counts, note }: { id: string; version: number; counts: { denomination: number; count: number }[]; note?: string }) =>
      api.post("/api/v1/sales/cash-shifts/{id}/close", { params: { id }, body: { counts, note }, ifMatch: version }),
    onSettled: reload,
  });
}

/** The bills posted while a shift was open, newest first (live for an open shift). */
export const useShiftTransactions = (id: string, page: number) =>
  useQuery({ queryKey: keys.cashShifts.transactions(id, page), queryFn: () => api.get("/api/v1/sales/cash-shifts/{id}/transactions", { params: { id }, query: { page, size: SHIFT_PAGE_SIZE } }), enabled: Boolean(id), placeholderData: keepPreviousData, refetchInterval: 60_000 });
