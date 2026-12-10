"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { PrescriptionCaptureRequest, PrescriptionDetail, PrescriptionOptions, PrescriptionPage, PrescriptionPolicy, PrescriptionSummary } from "@meno/api-client";
import type { PrescriptionCapture } from "@meno/validation";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export type { PrescriptionSummary, PrescriptionPage, PrescriptionOptions, PrescriptionDetail };
export type PrescriptionFilter = { purpose: string; q?: string; schedule?: string; from?: string; to?: string };
export const PRESCRIPTION_PAGE_SIZE = 25;

export function usePrescriptionOptions() {
  return useQuery({ queryKey: keys.prescriptions.options, queryFn: () => api.get("/api/v1/prescriptions/options"), staleTime: 5 * 60_000 });
}
export function usePrescriptions(filter: PrescriptionFilter, page: number) {
  return useQuery({
    queryKey: keys.prescriptions.list(filter, page),
    queryFn: () => api.get("/api/v1/prescriptions", { query: { ...filter, page, size: PRESCRIPTION_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled: Boolean(filter.purpose) && (!filter.q || filter.q.length >= 2),
  });
}
export function usePrescription(id: string, purpose: string) {
  return useQuery({
    queryKey: keys.prescriptions.detail(id, purpose),
    queryFn: () => api.get("/api/v1/prescriptions/{id}", { params: { id }, query: { purpose } }),
    enabled: Boolean(id && purpose),
  });
}
export function useCreatePrescription() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (body: PrescriptionCapture) => api.post("/api/v1/prescriptions", { body: body as unknown as PrescriptionCaptureRequest }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.prescriptions.all }),
  });
}
export function useUploadPrescriptionAttachment() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ id, file }: { id: string; file: File }) => {
      const formData = new FormData(); formData.set("file", file);
      return api.post("/api/v1/prescriptions/{id}/attachments", { params: { id }, formData });
    },
    onSuccess: (_data, { id }) => queryClient.invalidateQueries({ queryKey: ["prescriptions", "detail", id] }),
  });
}
export function usePrescriptionPolicy() {
  return useQuery({ queryKey: keys.prescriptions.policy, queryFn: () => api.get("/api/v1/prescriptions/policy") });
}
export function useSetPrescriptionLegalHold() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (legalHold: boolean) => api.put("/api/v1/prescriptions/policy/legal-hold", { body: { legalHold } }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: keys.prescriptions.all }),
  });
}

export async function downloadPrescriptionAttachment(id: string, attachmentId: string, purpose: string): Promise<{ blob: Blob; filename: string }> {
  const result = await api.download("/api/v1/prescriptions/{id}/attachments/{attachmentId}/content", {
    params: { id, attachmentId }, query: { purpose },
  });
  const filename = /filename="?([^";]+)"?/i.exec(result.contentDisposition ?? "")?.[1]?.trim() || "prescription-file";
  return { blob: result.blob, filename };
}
