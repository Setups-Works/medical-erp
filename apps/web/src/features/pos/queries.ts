"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { PosBillRequest } from "@meno/api-client";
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

export const usePosOptions = (enabled: boolean) =>
  useQuery({ queryKey: keys.pos.options, queryFn: () => api.get("/api/v1/pos/options"), enabled });

/** Medicines with their sellable batches. Never cached for long: stock moves with every bill at every counter. */
export const usePosItems = (branchId: string | undefined, q: string) =>
  useQuery({
    queryKey: keys.pos.items(branchId ?? "", q),
    queryFn: () => api.get("/api/v1/pos/items", { query: { q, branchId } }),
    enabled: q.trim().length >= 2,
    staleTime: 0,
    placeholderData: keepPreviousData,
    retry: false,
  });

/** The server prices the bill: the screen never adds up money itself. */
export const usePosQuote = (bill: PosBillRequest | null, approvalKey?: string) =>
  useQuery({
    queryKey: keys.pos.quote(bill, approvalKey),
    queryFn: () => api.post("/api/v1/pos/quote", { body: bill!, query: { approvalKey } }),
    enabled: bill !== null,
    placeholderData: keepPreviousData,
    retry: false,
    // While a manager is asked about this bill's discount, look again every few seconds: the quote works once it is approved (POS-21).
    refetchInterval: (q) => (approvalKey && q.state.status === "error" ? 4000 : false),
  });

/** Asks a manager to allow this bill's discount above the limit; the bill's own client id is what the approval is tied to. */
export function useAskDiscountApproval() {
  return useMutation({ mutationFn: (body: { billKey: string; branchId?: string; percent: string }) => api.post("/api/v1/approvals/discount", { body }) });
}

/** One Idempotency-Key per bill: a retry after a lost connection returns the same bill instead of a second one. */
export function usePostBill() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, key }: { body: PosBillRequest; key: string }) => api.post("/api/v1/pos/bills", { body, idempotencyKey: key }),
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: keys.pos.all });
      void qc.invalidateQueries({ queryKey: keys.sales.all });
    },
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
