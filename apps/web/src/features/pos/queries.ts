"use client";

import { useQuery } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** Counter preferences for the POS screen; sales.invoice.view is sufficient for this read-only list. */
export function usePosCounters(enabled: boolean) {
  return useQuery({
    queryKey: [...keys.devices.counters, "pos"],
    queryFn: () => api.get("/api/v1/sync/counters", { query: { active: true, page: 0, size: 200 } }),
    enabled,
    retry: false,
  });
}

/** What to warn about when a customer is chosen for a sale: a GSTIN the portal showed as cancelled or suspended (PTY-15). */
export function useSaleCheck(customerId: string) {
  return useQuery({
    queryKey: keys.pos.saleCheck(customerId),
    queryFn: () => api.get("/api/v1/customers/{id}/sale-check", { params: { id: customerId } }),
    enabled: Boolean(customerId),
    retry: false,
  });
}
