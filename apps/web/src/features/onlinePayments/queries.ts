"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { OnlinePayment } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const ONLINE_PAGE_SIZE = 25;
export type OnlineFilter = { show: "UNBILLED" | "PAID" | "REFUNDED" | "ALL"; from?: string; to?: string };

export const useOnlinePayments = (filter: OnlineFilter, page: number, enabled: boolean) =>
  useQuery({ queryKey: keys.onlinePayments.list(filter, page), queryFn: () => api.get("/api/v1/online-payments", { query: { ...filter, page, size: ONLINE_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });
export const useOnlinePayment = (id: string) => useQuery({ queryKey: keys.onlinePayments.one(id), queryFn: () => api.get("/api/v1/online-payments/{id}", { params: { id } }) });

function useKeep<T>(id: string, fn: (v: T) => Promise<OnlinePayment>) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: fn,
    onSuccess: (now) => qc.setQueryData(keys.onlinePayments.one(id), now),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.onlinePayments.all }),
  });
}
export const useCheckOnlinePayment = (id: string) => useKeep<void>(id, () => api.post("/api/v1/online-payments/{id}/check", { params: { id } }));
export const useRefundOnlinePayment = (id: string) =>
  useKeep(id, ({ body, key }: { body: { amount: string; creditNoteId?: string; reason: string }; key: string }) => api.post("/api/v1/online-payments/{id}/refunds", { params: { id }, body, idempotencyKey: key }));
