"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import type { OnboardLine } from "./onboardUtils";

// ---------------------------------------------------------------- medicine onboarding from a bill (MKT-09)

/** Whether bill lines may be read with AI, and what is missing when not. */
export const useItemProposalHome = (enabled: boolean) => useQuery({ queryKey: keys.assistant.items, queryFn: () => api.get("/api/v1/assistant/item-proposals"), enabled, retry: false });

export function useSetItemProposals() {
  const qc = useQueryClient();
  return useMutation({ mutationFn: (enabled: boolean) => api.put("/api/v1/assistant/item-proposals/setting", { body: { enabled } }), onSuccess: (home) => qc.setQueryData(keys.assistant.items, home) });
}

/** Asks for proposals for a few lines. It saves no medicine. */
export function useProposeItems() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { headings: string[]; lines: OnboardLine[] }) => api.post("/api/v1/assistant/item-proposals", { body }),
    onSettled: () => { void qc.invalidateQueries({ queryKey: keys.assistant.items }); },
  });
}
