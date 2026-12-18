"use client";

import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const HISTORY_PAGE_SIZE = 25;

/** The date filter of the Bills and Returns lists (inclusive yyyy-MM-dd days; undefined = no limit). */
export type HistoryFilter = { from?: string; to?: string };

/** Header figures, outstanding and refill pattern of one retail customer. A 404 means unknown, not a retail customer, or not this pharmacy's. */
export function useCustomerHistorySummary(customerId: string) {
  return useQuery({
    queryKey: keys.crm.historySummary(customerId),
    queryFn: () => api.get("/api/v1/customers/{customerId}/history/summary", { params: { customerId } }),
    enabled: Boolean(customerId),
  });
}

/** One page of the customer's posted bills, newest first. The previous page stays while the next loads. */
export function useCustomerHistoryBills(customerId: string, filter: HistoryFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.crm.historyBills(customerId, filter, page),
    queryFn: () => api.get("/api/v1/customers/{customerId}/history/bills", { params: { customerId }, query: { ...filter, page, size: HISTORY_PAGE_SIZE } }),
    enabled: Boolean(customerId) && enabled,
    placeholderData: keepPreviousData,
  });
}

/** One page of the customer's posted credit notes (returns), newest first. */
export function useCustomerHistoryReturns(customerId: string, filter: HistoryFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.crm.historyReturns(customerId, filter, page),
    queryFn: () => api.get("/api/v1/customers/{customerId}/history/returns", { params: { customerId }, query: { ...filter, page, size: HISTORY_PAGE_SIZE } }),
    enabled: Boolean(customerId) && enabled,
    placeholderData: keepPreviousData,
  });
}

/**
 * Prescriptions linked to the customer's bills and their prescribers. Restricted: only runs once a purpose is chosen, and the API
 * records an access event for every prescription shown, so nothing re-reads in the background (no refetch on focus or reconnect)
 * and nothing is kept after the tab is left: coming back is a new, logged read.
 */
export function useCustomerHistoryPrescriptions(customerId: string, purpose: string, page: number) {
  return useQuery({
    queryKey: keys.crm.historyPrescriptions(customerId, purpose, page),
    queryFn: () => api.get("/api/v1/customers/{customerId}/history/prescriptions", { params: { customerId }, query: { purpose, page, size: HISTORY_PAGE_SIZE } }),
    enabled: Boolean(customerId) && Boolean(purpose),
    placeholderData: keepPreviousData,
    gcTime: 0,
    staleTime: Infinity,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
  });
}
