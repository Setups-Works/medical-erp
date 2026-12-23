"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { fileNameFromDisposition } from "@/features/catalog/utils";
import { triggerBlobDownload } from "@/features/admin/imports/queries";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- Export centre (RPT-11, ADM-07, SEC-11)

export const EXPORT_PAGE_SIZE = 25;
export type ExportJobFilter = { status?: string };

export const useExportOptions = (enabled = true) => useQuery({ queryKey: keys.exportCentre.options, queryFn: () => api.get("/api/v1/exports/options"), staleTime: 60_000, enabled });
export const useExportFields = (enabled = true) => useQuery({ queryKey: keys.exportCentre.fields, queryFn: () => api.get("/api/v1/exports/fields"), staleTime: 60_000, enabled });
export const useExportJobs = (filter: ExportJobFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.exportCentre.jobs(filter, page), queryFn: () => api.get("/api/v1/exports", { query: { ...filter, page, size: EXPORT_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });
export const useExportSchedules = (enabled = true) => useQuery({ queryKey: keys.exportCentre.schedules, queryFn: () => api.get("/api/v1/exports/schedules"), enabled });

function useWrite<T, R>(fn: (v: T) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.exportCentre.all }); } });
}

type CreateBody = { id: string; sourceCode?: string; format: string; filters: Record<string, string> };
/** The id is made once per form, so a double click or a retry asks for one export. */
export const useCreateExport = () => useWrite((body: CreateBody) => api.post("/api/v1/exports", { body }));
export const useRunExport = () => useWrite((id: string) => api.post("/api/v1/exports/{id}/run", { params: { id } }));
export const useCancelExport = () => useWrite((id: string) => api.post("/api/v1/exports/{id}/cancel", { params: { id } }));

/** Fetches the file with the signed-in session (a plain link would carry no token) and saves it. */
export function useDownloadExport() {
  return useMutation({
    mutationFn: async (id: string) => {
      const res = await api.download("/api/v1/exports/{id}/file", { params: { id }, accept: "*/*, application/problem+json;q=0.9" });
      const name = fileNameFromDisposition(res.contentDisposition, "export");
      triggerBlobDownload(res.blob, name);
      return name;
    },
  });
}

export type ScheduleBody = { id: string; name: string; sourceCode: string; format: string; filters: Record<string, string>; period: string; frequency: string; runDay?: number; runHour: number; recipients: string[]; active?: boolean };
export const useCreateSchedule = () => useWrite((body: ScheduleBody) => api.post("/api/v1/exports/schedules", { body }));
export const useUpdateSchedule = () => useWrite(({ id, version, body }: { id: string; version: number; body: ScheduleBody }) => api.put("/api/v1/exports/schedules/{id}", { params: { id }, body, ifMatch: version }));
export const useDeleteSchedule = () => useWrite((id: string) => api.delete("/api/v1/exports/schedules/{id}", { params: { id } }));
