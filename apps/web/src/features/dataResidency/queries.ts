"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { fileNameFromDisposition } from "@/features/catalog/utils";
import { triggerBlobDownload } from "@/features/admin/imports/queries";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- Data residency and leaving Marunthagam (PLT-37)

export const useDataResidency = (enabled = true) => useQuery({ queryKey: keys.dataResidency.status, queryFn: () => api.get("/api/v1/data-residency"), enabled });
export const useExitCertificate = (id: string | null) => useQuery({ queryKey: keys.dataResidency.certificate(id ?? ""), queryFn: () => api.get("/api/v1/data-residency/exit/{id}/certificate", { params: { id: id ?? "" } }), enabled: id !== null });

function useWrite<T, R>(fn: (v: T) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.dataResidency.all }); } });
}

/** The id is made once per form, so a double click or a retry asks once. */
export const useRequestExit = () => useWrite((body: { id: string; reason?: string }) => api.post("/api/v1/data-residency/exit", { body }));
export const useCancelExit = () => useWrite((id: string) => api.post("/api/v1/data-residency/exit/{id}/cancel", { params: { id } }));
export const useTakeExport = () => useWrite((id: string) => api.post("/api/v1/data-residency/exit/{id}/export", { params: { id } }));
export const useCompleteExit = () => useWrite(({ id, confirm }: { id: string; confirm: string }) => api.post("/api/v1/data-residency/exit/{id}/complete", { params: { id }, body: { confirm } }));

/** Fetches a file with the signed-in session (a plain link would carry no token) and saves it. */
export function useDownloadExitFile(kind: "export" | "certificate") {
  return useMutation({
    mutationFn: async (id: string) => {
      const res = kind === "export"
        ? await api.download("/api/v1/data-residency/exit/{id}/export", { params: { id }, accept: "*/*, application/problem+json;q=0.9" })
        : await api.download("/api/v1/data-residency/exit/{id}/certificate.pdf", { params: { id }, accept: "*/*, application/problem+json;q=0.9" });
      const name = fileNameFromDisposition(res.contentDisposition, kind);
      triggerBlobDownload(res.blob, name);
      return name;
    },
  });
}
