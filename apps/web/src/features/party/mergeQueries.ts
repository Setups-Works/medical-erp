"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { PartyMergeForm } from "@marunthagam/validation";
import { usePickList } from "@/hooks/usePickList";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- party merge (PTY-31, /api/v1/parties/merge)

/** Parties of one kind to choose from: all of them until something is typed. */
export const usePartyMergeCandidates = (kind: string, text: string) =>
  usePickList({ key: [...keys.party.all, "mergePick", kind], text, fetchPage: (q, page, size) => api.get("/api/v1/parties/merge/candidates", { query: { kind, q, page, size } }) });

/** What merging `mergeId` into `keepId` would do (fields side by side, linked records). Changes nothing. Asked once both are picked. */
export const usePartyMergePreview = (keepId: string, mergeId: string) =>
  useQuery({
    queryKey: keys.party.mergePreview(keepId, mergeId),
    queryFn: () => api.get("/api/v1/parties/merge/preview", { query: { keepId, mergeId } }),
    enabled: Boolean(keepId && mergeId && keepId !== mergeId),
    retry: false,
  });

/** Merges the duplicate into the survivor under the versions the person saw. Final, so never optimistic: every supplier / customer list and detail reloads afterwards. */
export function useMergeParties() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: PartyMergeForm) => api.post("/api/v1/parties/merge", { body }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.party.all }),
  });
}
