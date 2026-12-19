"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export type CashEntryType = "EXPENSE" | "INCOME";

export const useCashEntries = (type: CashEntryType, from: string, to: string) =>
  useQuery({
    queryKey: keys.books.cashEntries(type, from, to),
    queryFn: () => api.get("/api/v1/accounting/cash-entries", { query: { type, from: from || undefined, to: to || undefined } }),
    placeholderData: keepPreviousData,
  });

export function useAddCashEntry() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { id: string; type: CashEntryType; date: string; accountId: string; moneyId: string; amount: string; narration?: string }) => api.post("/api/v1/accounting/cash-entries", { body }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.books.all }),
  });
}

export function useReverseCashEntry(type: CashEntryType) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api.post("/api/v1/accounting/cash-entries/{id}/reverse", { params: { id }, query: { type } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.books.all }),
  });
}
