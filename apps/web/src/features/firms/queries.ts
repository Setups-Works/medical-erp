"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { FirmRequest, NewFirmRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- firms (tenancy /api/v1/firms, PLT-02)

/** The business's firms, the main one first. A business has a handful, so the API answers in one page. */
export const useFirms = (enabled = true) => useQuery({ queryKey: keys.firms.list, queryFn: () => api.get("/api/v1/firms"), enabled });

/** Registration types (and whether each needs a GSTIN), states, editions and the financial year's start month. */
export const useFirmOptions = (enabled = true) => useQuery({ queryKey: keys.firms.options, queryFn: () => api.get("/api/v1/firms/options"), staleTime: 60_000, enabled });

function useFirmInvalidation() {
  const qc = useQueryClient();
  // Branch pages show the firm's name and count, so they refresh too.
  // The edition decides the menus and the landing page.
  return () =>
    Promise.all([keys.firms.all, keys.branches.all, keys.myEdition, keys.homeDashboard].map((queryKey) => qc.invalidateQueries({ queryKey })));
}

export function useCreateFirm() {
  const done = useFirmInvalidation();
  return useMutation({ mutationFn: (body: NewFirmRequest) => api.post("/api/v1/firms", { body }), onSuccess: done });
}

export function useUpdateFirm() {
  const done = useFirmInvalidation();
  return useMutation({
    mutationFn: ({ id, body, version }: { id: string; body: FirmRequest; version: number }) => api.put("/api/v1/firms/{id}", { params: { id }, body, ifMatch: version }),
    onSuccess: done,
  });
}

export function useSetFirmActive() {
  const done = useFirmInvalidation();
  return useMutation({
    mutationFn: ({ id, active, version }: { id: string; active: boolean; version: number }) => api.put("/api/v1/firms/{id}/active", { params: { id }, body: { active }, ifMatch: version }),
    onSuccess: done,
  });
}
