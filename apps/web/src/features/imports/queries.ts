"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { ImportJobView } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import { JOB_PAGE_SIZE, ROW_PAGE_SIZE, pollListWhileWorking, pollWhileWorking, type RowStatus } from "./utils";

const k = keys.imports;

/** What can be imported, with each type's columns, limits and whether this person may use it (all from the API). */
export const useImportTypes = (enabled = true) => useQuery({ queryKey: k.types, queryFn: () => api.get("/api/v1/imports/types"), staleTime: 60_000, enabled });

/** The programs whose exports can be read (PLT-26) and whether this business switched that on in Settings. */
export const useImportSources = (enabled = true) => useQuery({ queryKey: k.sources, queryFn: () => api.get("/api/v1/imports/sources"), staleTime: 60_000, enabled });

/** Do the opening balances of parties and ledger accounts debit as much as they credit? (needs accounting.opening.view) */
export const useOpeningCheck = (enabled = true) =>
  useQuery({ queryKey: k.openingCheck, queryFn: () => api.get("/api/v1/accounting/opening-balance-check"), staleTime: 15_000, enabled, retry: false });

export type JobFilter = { type?: string; status?: string };

/** Newest first; keeps asking while any job on the page is still being checked or imported. */
export function useImportJobs(filter: JobFilter, page: number, enabled = true) {
  return useQuery({
    queryKey: k.list(filter, page),
    queryFn: () => api.get("/api/v1/imports", { query: { ...filter, page, size: JOB_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    refetchInterval: (q) => pollListWhileWorking(q.state.data?.items),
    enabled,
  });
}

/** One job; polled while it is checked or imported, so the screen follows it to the end without a reload. */
export const useImportJob = (id: string) =>
  useQuery({
    queryKey: k.job(id),
    queryFn: () => api.get("/api/v1/imports/{id}", { params: { id } }),
    enabled: Boolean(id),
    refetchInterval: (q) => pollWhileWorking(q.state.data),
  });

/** The job's rows; `status` undefined = every row. The job's status is in the key so rows are re-read when it moves. */
export function useImportRows(job: ImportJobView | undefined, status: RowStatus | undefined, page: number) {
  const id = job?.id ?? "";
  return useQuery({
    queryKey: k.rows(id, job?.status ?? "", status ?? "ALL", page),
    queryFn: () => api.get("/api/v1/imports/{id}/rows", { params: { id }, query: { status, page, size: ROW_PAGE_SIZE } }),
    enabled: Boolean(job) && job?.status !== "UPLOADED" && job?.status !== "VALIDATING",
    placeholderData: keepPreviousData,
  });
}

/** The CSV of a template or of a job's error rows, as text (the API sends text/csv). */
export const fetchTemplate = (type: string): Promise<string> =>
  api.get("/api/v1/imports/types/{type}/template", { params: { type }, responseType: "text" }) as unknown as Promise<string>;
export const fetchErrorFile = (id: string): Promise<string> => api.get("/api/v1/imports/{id}/errors", { params: { id }, responseType: "text" }) as unknown as Promise<string>;

function useJobWrites() {
  const qc = useQueryClient();
  return {
    /** Put the answer in the job's cache (so the screen shows the new state at once) and refresh the lists and rows. */
    done: (job: ImportJobView | undefined, id?: string) => {
      if (job?.id) qc.setQueryData(k.job(job.id), job);
      return Promise.all([qc.invalidateQueries({ queryKey: [...k.all, "list"] }), qc.invalidateQueries({ queryKey: [...k.all, "rows"] }), id && !job ? qc.invalidateQueries({ queryKey: k.job(id) }) : undefined]);
    },
  };
}

export function useUploadImport() {
  const { done } = useJobWrites();
  return useMutation({
    mutationFn: ({ type, file, createMissing, source }: { type: string; file: File; createMissing?: boolean; source?: string }) => {
      const formData = new FormData();
      formData.append("type", type);
      formData.append("file", file);
      if (createMissing) formData.append("createMissing", "true");
      if (source) formData.append("source", source);
      return api.post("/api/v1/imports", { formData });
    },
    onSuccess: (job) => done(job),
  });
}

/** Never optimistic: the valid rows are created on the server in one go. `version` is the job's ETag. */
export function useApproveImport() {
  const { done } = useJobWrites();
  return useMutation({
    mutationFn: ({ id, version }: { id: string; version: number }) => api.post("/api/v1/imports/{id}/approve", { params: { id }, ifMatch: version }),
    onSuccess: (job, vars) => done(job, vars.id),
  });
}

export function useRerunImport() {
  const { done } = useJobWrites();
  return useMutation({ mutationFn: (id: string) => api.post("/api/v1/imports/{id}/rerun", { params: { id } }), onSuccess: (job) => done(job) });
}

export function useDiscardImport() {
  const { done } = useJobWrites();
  return useMutation({
    mutationFn: ({ id, version }: { id: string; version: number }) => api.post("/api/v1/imports/{id}/discard", { params: { id }, ifMatch: version }),
    onSuccess: (job, vars) => done(job, vars.id),
  });
}
