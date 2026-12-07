"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { isApiError, type DoctorRequest } from "@meno/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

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
