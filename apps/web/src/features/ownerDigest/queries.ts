"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- Owner daily digest (NTF-07)

export const DIGEST_PAGE_SIZE = 25;

export const useDigestSettings = (enabled = true) => useQuery({ queryKey: keys.ownerDigest.settings, queryFn: () => api.get("/api/v1/owner-digest"), enabled });
export const useDigestPreview = (enabled = true) => useQuery({ queryKey: keys.ownerDigest.preview, queryFn: () => api.get("/api/v1/owner-digest/preview"), enabled });
export const useDigestRuns = (page: number, enabled = true) => useQuery({ queryKey: keys.ownerDigest.runs(page), queryFn: () => api.get("/api/v1/owner-digest/runs", { query: { page, size: DIGEST_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });

function useWrite<T, R>(fn: (v: T) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.ownerDigest.all }); } });
}

export type DigestBody = { enabled: boolean; sendHour: number; sections: string[]; viaEmail: boolean; emailTo: string[]; viaWhatsapp: boolean; whatsappTo: string[] };
/** First save has no version; later saves send the one they loaded. */
export const useSaveDigest = () => useWrite(({ version, body }: { version?: number; body: DigestBody }) => api.put("/api/v1/owner-digest", { body, ifMatch: version }));
export const useSendDigest = () => useWrite(() => api.post("/api/v1/owner-digest/send"));
