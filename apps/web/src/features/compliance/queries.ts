"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { isApiError, type BannedDrugLiftRequest, type BannedDrugRequest, type DoctorRequest } from "@meno/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import { BANNED_PAGE_SIZE } from "./bannedDrugs";

export const DOCTOR_PAGE_SIZE = 50;

export type DoctorFilter = { q?: string; active?: boolean };

export function useDoctors(filter: DoctorFilter, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.compliance.doctors(filter, page),
    queryFn: () => api.get("/api/v1/doctors", { query: { ...filter, page, size: DOCTOR_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** The states for the council and the address; they change rarely. */
export const useDoctorOptions = (enabled: boolean) =>
  useQuery({ queryKey: keys.compliance.doctorOptions, queryFn: () => api.get("/api/v1/doctors/options"), staleTime: 60 * 60_000, enabled });

export function useSaveDoctor() {
  const client = useQueryClient();
  const reload = () => client.invalidateQueries({ queryKey: keys.compliance.all });
  return useMutation({
    mutationFn: ({ id, version, body }: { id?: string; version?: number; body: DoctorRequest }) =>
      id ? api.put("/api/v1/doctors/{id}", { params: { id }, body, ifMatch: version ?? 0 }) : api.post("/api/v1/doctors", { body }),
    onSuccess: reload,
    // Someone else saved first: reload so the list shows what they wrote.
    onError: (e) => (isApiError(e) && e.code === "COMMON_VERSION_CONFLICT" ? reload() : undefined),
  });
}

// ---------------------------------------------------------------- banned and recalled drugs (CAT-12)

export type BannedFilter = { q?: string; kind?: string; status: string };

/** `status` is ACTIVE, LIFTED or ALL; the summary counts in the answer cover the whole list whatever the filter. */
export function useBannedDrugs(filter: BannedFilter, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.compliance.banned(filter, page),
    queryFn: () => api.get("/api/v1/compliance/banned-drugs", { query: { ...filter, page, size: BANNED_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** The kinds, the limits and the mode (ADVISORY until billing and purchase check the list). */
export const useBannedDrugOptions = (enabled: boolean) =>
  useQuery({ queryKey: keys.compliance.bannedOptions, queryFn: () => api.get("/api/v1/compliance/banned-drugs/options"), staleTime: 60 * 60_000, enabled });

/** One Idempotency-Key per open form, so a retry after a dropped connection never records the notice twice. */
export function useRecordBannedDrug() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ body, key }: { body: BannedDrugRequest; key: string }) => api.post("/api/v1/compliance/banned-drugs", { body, idempotencyKey: key }),
    onSuccess: () => client.invalidateQueries({ queryKey: keys.compliance.all }),
  });
}

export function useLiftBannedDrug() {
  const client = useQueryClient();
  const reload = () => client.invalidateQueries({ queryKey: keys.compliance.all });
  return useMutation({
    mutationFn: ({ id, version, body }: { id: string; version: number; body: BannedDrugLiftRequest }) =>
      api.post("/api/v1/compliance/banned-drugs/{id}/lift", { params: { id }, body, ifMatch: version }),
    onSuccess: reload,
    // Someone else changed or lifted it first: reload so the list shows what they did.
    onError: (e) => (isApiError(e) && (e.code === "COMMON_VERSION_CONFLICT" || e.code === "COMPLIANCE_BANNED_ALREADY_LIFTED") ? reload() : undefined),
  });
}
