"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { CardTerminalRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const useCardTerminals = () => useQuery({ queryKey: keys.cardTerminals, queryFn: () => api.get("/api/v1/card-terminals") });

/** Add a card machine, or change one when `id` is given. */
export function useSaveCardTerminal() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version, body }: { id?: string; version: number; body: CardTerminalRequest }) =>
      id ? api.put("/api/v1/card-terminals/{id}", { params: { id }, body, ifMatch: version }) : api.post("/api/v1/card-terminals", { body }),
    onSettled: () => {
      void qc.invalidateQueries({ queryKey: keys.cardTerminals });
      // The counter offers the machines in use.
      void qc.invalidateQueries({ queryKey: keys.pos.options });
    },
  });
}
