"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** The ledger groups and ledgers; the API creates the default chart on the first read (ACX-15). */
export const useChart = (enabled: boolean) => useQuery({ queryKey: keys.books.chart, queryFn: () => api.get("/api/v1/accounting/chart"), enabled });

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
