"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const VOUCHER_PAGE_SIZE = 25;

export const useVoucherOptions = () => useQuery({ queryKey: keys.vouchers.options, queryFn: () => api.get("/api/v1/stock-vouchers/options"), staleTime: 5 * 60_000 });

export const useVouchers = (direction: string, status: string, q: string, page: number, enabled: boolean) =>
  useQuery({
    queryKey: keys.vouchers.list(direction, status, q, page),
    queryFn: () => api.get("/api/v1/stock-vouchers", { query: { direction: direction || undefined, status: status || undefined, q: q || undefined, page, size: VOUCHER_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });

export const useVoucher = (id: string) => useQuery({ queryKey: keys.vouchers.detail(id), queryFn: () => api.get("/api/v1/stock-vouchers/{id}", { params: { id } }), enabled: Boolean(id) });

/** Stock changes, so everything in inventory reloads too. */
function useReload() {
  const qc = useQueryClient();
  return () => {
    void qc.invalidateQueries({ queryKey: keys.vouchers.all });
    void qc.invalidateQueries({ queryKey: ["inventory"] });
  };
}

export type VoucherBody = { branchId: string; direction: "IN" | "OUT"; reasonCode: string; partyName?: string; reference?: string; notes?: string; lines: { itemId?: string; batchId?: string; batchNo?: string; expiry?: string; mrp?: string; unitCost?: string; qty: string }[] };

/** Posts a voucher; the key (a client UUID) makes a retry return the same voucher. */
export function usePostVoucher() {
  const reload = useReload();
  return useMutation({ mutationFn: ({ body, key }: { body: VoucherBody; key: string }) => api.post("/api/v1/stock-vouchers", { body, idempotencyKey: key }), onSuccess: reload });
}

export function useReverseVoucher() {
  const reload = useReload();
  return useMutation({ mutationFn: ({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/stock-vouchers/{id}/reverse", { params: { id }, body: { reason }, ifMatch: version }), onSettled: reload });
}
