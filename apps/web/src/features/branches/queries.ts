"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { BranchLicencesRequest, BranchSettingsRequest, NewBranchRequest, StorePageRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- branch settings (tenancy /api/v1/branches, PLT-03)

export const BRANCH_PAGE_SIZE = 50;

/** The firms (for the "add to" choice and the filter) and the kinds of licence. */
export const useBranchOptions = (enabled = true) => useQuery({ queryKey: keys.branches.options, queryFn: () => api.get("/api/v1/branches/options"), staleTime: 60_000, enabled });

/** Branches, head office first; `companyId` narrows to one firm. The previous page stays while the next loads. */
export function useBranches(companyId: string | undefined, page: number, enabled = true) {
  return useQuery({
    queryKey: keys.branches.list(companyId, page),
    queryFn: () => api.get("/api/v1/branches", { query: { companyId, page, size: BRANCH_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

function useBranchInvalidation() {
  const qc = useQueryClient();
  // A firm's branch count changes with a branch, so the firms refresh too.
  return () => Promise.all([qc.invalidateQueries({ queryKey: keys.branches.all }), qc.invalidateQueries({ queryKey: keys.firms.all })]);
}

export function useCreateBranch() {
  const done = useBranchInvalidation();
  return useMutation({ mutationFn: (body: NewBranchRequest) => api.post("/api/v1/branches", { body }), onSuccess: done });
}

export function useUpdateBranch() {
  const done = useBranchInvalidation();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: BranchSettingsRequest; version: number }) => api.put("/api/v1/branches/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: done,
  });
}

export function useSetBranchStatus() {
  const done = useBranchInvalidation();
  return useMutation({
    mutationFn: ({ id, active, version }: { id: string; active: boolean; version: number }) => api.put("/api/v1/branches/{id}/status", { params: { id }, body: { active }, ifMatch: version }),
    onSuccess: done,
  });
}

export function useSaveBranchLicences() {
  const done = useBranchInvalidation();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: BranchLicencesRequest; version: number }) => api.put("/api/v1/branches/{id}/licences", { params: { id }, body, ifMatch: version }),
    onSuccess: done,
  });
}

// ---------------------------------------------------------------- the branch's public page (OMN-01)

export const useStorePageSettings = (id: string) => useQuery({ queryKey: keys.branches.storePage(id), queryFn: () => api.get("/api/v1/branches/{id}/store-page", { params: { id } }) });

export function useSaveStorePage(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, version }: { body: StorePageRequest; version: number }) => api.put("/api/v1/branches/{id}/store-page", { params: { id }, body, ifMatch: version }),
    onSuccess: (data) => qc.setQueryData(keys.branches.storePage(id), data),
  });
}

export const useStorePage = (slug: string) => useQuery({ queryKey: keys.branches.publicPage(slug), queryFn: () => api.get("/api/v1/public/stores/{slug}", { params: { slug } }), enabled: slug !== "", retry: false });
