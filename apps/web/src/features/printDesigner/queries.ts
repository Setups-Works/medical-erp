"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { fileNameFromDisposition } from "@/features/catalog/utils";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- Print designer (DOC-05)

export const usePrintDesignOptions = (enabled = true) => useQuery({ queryKey: keys.printDesign.options, queryFn: () => api.get("/api/v1/print-designs/options"), staleTime: 60_000, enabled });
export const usePrintDesign = (docType: string, enabled = true) =>
  useQuery({ queryKey: keys.printDesign.one(docType), queryFn: () => api.get("/api/v1/print-designs/{docType}", { params: { docType } }), enabled: enabled && Boolean(docType) });

/** The logo as an object URL (a plain image link would carry no token); changes with the design's version. Null when there is none. */
export function usePrintLogo(docType: string, hasLogo: boolean, version: number) {
  return useQuery({
    queryKey: keys.printDesign.logo(docType, version),
    queryFn: async () => {
      const res = await api.download("/api/v1/print-designs/{docType}/logo", { params: { docType }, accept: "image/*, application/problem+json;q=0.9" });
      fileNameFromDisposition(res.contentDisposition, "logo");
      return URL.createObjectURL(res.blob);
    },
    enabled: hasLogo && Boolean(docType),
    staleTime: Infinity,
  });
}

function useWrite<T, R>(fn: (v: T) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.printDesign.all }); } });
}

type SaveBody = { fields: string[]; terms?: string; copies: number; copyLabels: string[] };
/** First save has no version; later saves send the one they loaded. */
export const useSavePrintDesign = () => useWrite(({ docType, version, body }: { docType: string; version?: number; body: SaveBody }) => api.put("/api/v1/print-designs/{docType}", { params: { docType }, body, ifMatch: version }));
export const useResetPrintDesign = () => useWrite((docType: string) => api.delete("/api/v1/print-designs/{docType}", { params: { docType } }));
export const useUploadPrintLogo = () =>
  useWrite(({ docType, file }: { docType: string; file: File }) => {
    const formData = new FormData();
    formData.append("file", file);
    return api.post("/api/v1/print-designs/{docType}/logo", { params: { docType }, formData });
  });
export const useRemovePrintLogo = () => useWrite((docType: string) => api.delete("/api/v1/print-designs/{docType}/logo", { params: { docType } }));
