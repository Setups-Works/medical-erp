"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { triggerBlobDownload } from "@/features/admin/imports/queries";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** The scan of one licence (PTY-19). */
export function useUploadLicenceScan(partyId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ licenceId, file }: { licenceId: string; file: File }) => {
      const formData = new FormData();
      formData.append("file", file);
      return api.put("/api/v1/parties/{partyId}/licences/{licenceId}/scan", { params: { partyId, licenceId }, formData });
    },
    onSuccess: () => Promise.all([qc.invalidateQueries({ queryKey: keys.party.customer(partyId) }), qc.invalidateQueries({ queryKey: keys.party.supplier(partyId) })]),
  });
}

export function useDownloadLicenceScan(partyId: string) {
  return useMutation({
    mutationFn: async ({ licenceId, number }: { licenceId: string; number: string }) => {
      const res = await api.download("/api/v1/parties/{partyId}/licences/{licenceId}/scan", { params: { partyId, licenceId } });
      const extension = res.blob.type === "application/pdf" ? "pdf" : res.blob.type === "image/png" ? "png" : "jpg";
      triggerBlobDownload(res.blob, `licence-${number.replace(/[^A-Za-z0-9-]+/g, "-")}.${extension}`);
    },
  });
}
