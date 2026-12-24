"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { ImportValidationResult } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import { fileNameFromDisposition } from "@/features/catalog/utils";

export function useImportTemplates() {
  return useQuery({
    queryKey: keys.imports.templates,
    queryFn: () => api.get("/api/v1/imports/templates"),
    staleTime: 5 * 60_000,
  });
}

export function triggerBlobDownload(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob);
  const a = document.createElement("a");
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export function useDownloadImportTemplate() {
  return useMutation({
    mutationFn: async ({ code, fallbackName }: { code: string; fallbackName: string }) => {
      const res = await api.download("/api/v1/imports/templates/{code}/download", { params: { code } });
      const name = fileNameFromDisposition(res.contentDisposition, fallbackName);
      triggerBlobDownload(res.blob, name);
      return name;
    },
  });
}

export function useValidateImportWorkbook() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ code, file }: { code: string; file: File }): Promise<ImportValidationResult> => {
      const formData = new FormData();
      formData.append("file", file);
      return api.post("/api/v1/imports/templates/{code}/validate", { params: { code }, formData });
    },
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.imports.templates }),
  });
}

export function useDownloadFailedRows() {
  return useMutation({
    mutationFn: async ({ jobId, fallbackName }: { jobId: string; fallbackName: string }) => {
      const res = await api.download("/api/v1/imports/jobs/{jobId}/failed-rows", { params: { jobId } });
      const name = fileNameFromDisposition(res.contentDisposition, fallbackName);
      triggerBlobDownload(res.blob, name);
      return name;
    },
  });
}
