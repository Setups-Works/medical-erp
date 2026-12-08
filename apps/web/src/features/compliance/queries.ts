"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { isApiError, type DoctorRequest, type NewCeilingPriceRequest } from "@meno/api-client";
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

// ---------------------------------------------------------------- NPPA ceiling prices (CMP-12)

export const CEILING_PAGE_SIZE = 25;
export const MRP_PAGE_SIZE = 25;

export type CeilingFilter = { q?: string; active?: boolean };
export type MrpStatus = "OVER" | "WITHIN" | "NO_RATE";

export function useCeilingPrices(filter: CeilingFilter, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.compliance.ceilings(filter, page),
    queryFn: () => api.get("/api/v1/compliance/ceiling-prices", { query: { ...filter, page, size: CEILING_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** The limits the form shows (from configuration); they change rarely. */
export const useCeilingOptions = (enabled: boolean) =>
  useQuery({ queryKey: keys.compliance.ceilingOptions, queryFn: () => api.get("/api/v1/compliance/ceiling-prices/options"), staleTime: 60 * 60_000, enabled });

/** The MRP check results: batches in stock whose medicine has a ceiling in force today. Advisory only. */
export function useMrpCheck(status: MrpStatus | undefined, page: number, enabled: boolean) {
  return useQuery({
    queryKey: keys.compliance.mrpCheck(status ?? "ALL", page),
    queryFn: () => api.get("/api/v1/compliance/ceiling-prices/mrp-check", { query: { status, page, size: MRP_PAGE_SIZE } }),
    placeholderData: keepPreviousData,
    enabled,
  });
}

/** `idempotencyKey`: one per open form, so a retried submit never records the entry twice. */
export function useCreateCeilingPrice() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ body, idempotencyKey }: { body: NewCeilingPriceRequest; idempotencyKey: string }) =>
      api.post("/api/v1/compliance/ceiling-prices", { body, idempotencyKey }),
    onSuccess: () => client.invalidateQueries({ queryKey: [...keys.compliance.all, "ceiling"] }),
  });
}

export function useEndCeilingPrice() {
  const client = useQueryClient();
  const reload = () => client.invalidateQueries({ queryKey: [...keys.compliance.all, "ceiling"] });
  return useMutation({
    mutationFn: ({ id, version, validTo }: { id: string; version: number; validTo: string }) =>
      api.post("/api/v1/compliance/ceiling-prices/{id}/end", { params: { id }, body: { validTo }, ifMatch: version }),
    onSuccess: reload,
    // Someone else ended or changed it first: reload so the list shows what they did.
    onError: (e) => (isApiError(e) && (e.code === "COMMON_VERSION_CONFLICT" || e.code === "COMPLIANCE_CEILING_ALREADY_ENDED") ? reload() : undefined),
  });
}
