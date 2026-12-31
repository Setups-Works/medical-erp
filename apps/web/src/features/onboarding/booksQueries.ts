"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** The ledger groups and ledgers; the API creates the default chart on the first read (ACX-15). */
export const useChart = (enabled: boolean) => useQuery({ queryKey: keys.books.chart, queryFn: () => api.get("/api/v1/accounting/chart"), enabled });

/** Every write refreshes the books and the Dr = Cr check. */
function useBooksWrite<T>(fn: (body: T) => Promise<unknown>) {
  const qc = useQueryClient();
  return useMutation<unknown, Error, T>({
    mutationFn: fn,
    onSuccess: () => Promise.all([qc.invalidateQueries({ queryKey: keys.books.all }), qc.invalidateQueries({ queryKey: keys.imports.openingCheck })]),
  });
}

export const useAddGroup = () => useBooksWrite((body: { parentId: string; name: string }) => api.post("/api/v1/accounting/ledger-groups", { body }));
export const useMoveGroup = () => useBooksWrite(({ id, parentId }: { id: string; parentId: string }) => api.put("/api/v1/accounting/ledger-groups/{id}/parent", { params: { id }, body: { parentId } }));
export const useDeleteGroup = () => useBooksWrite((id: string) => api.delete("/api/v1/accounting/ledger-groups/{id}", { params: { id } }));
export const useAddGroupLedger = () => useBooksWrite((body: { groupId: string; kind: string; name: string }) => api.post("/api/v1/accounting/ledgers", { body }));
export const useSetOpening = () => useBooksWrite(({ id, ...body }: { id: string; amount: string; side?: string }) => api.put("/api/v1/accounting/ledgers/{id}/opening", { params: { id }, body }));

export function useRenameAccount() {
  const qc = useQueryClient();
  return useMutation<unknown, Error, { kind: "ledger" | "group"; id: string; name: string }>({
    mutationFn: ({ kind, id, name }) =>
      kind === "ledger"
        ? api.put("/api/v1/accounting/ledgers/{id}", { params: { id }, body: { name } })
        : api.put("/api/v1/accounting/ledger-groups/{id}", { params: { id }, body: { name } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.books.all }),
  });
}
