"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- Clone set-up (PLT-31)

export const useCloneOptions = (enabled = true) => useQuery({ queryKey: keys.branchClone.options, queryFn: () => api.get("/api/v1/branch-clone/options"), enabled });
export const useClonePreview = (source: string, target: string) =>
  useQuery({ queryKey: keys.branchClone.preview(source, target), queryFn: () => api.get("/api/v1/branch-clone/preview", { query: { sourceBranchId: source, targetBranchId: target } }), enabled: source !== "" && target !== "" && source !== target });
export const useCloneHistory = (page: number, enabled = true) => useQuery({ queryKey: keys.branchClone.history(page), queryFn: () => api.get("/api/v1/branch-clone/history", { query: { page } }), placeholderData: keepPreviousData, enabled });

/** The id is made once per form, so a double click or a retry clones once. */
export function useCloneBranch() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { id: string; sourceBranchId: string; targetBranchId: string; kinds: string[] }) => api.post("/api/v1/branch-clone", { body }),
    onSettled: () => { void qc.invalidateQueries({ queryKey: keys.branchClone.all }); },
  });
}
