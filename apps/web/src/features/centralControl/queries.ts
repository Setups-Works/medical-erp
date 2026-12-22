"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- Head-office control for chains (PLT-29)

export const PUSH_PAGE_SIZE = 10;

export const useCentralControl = (enabled = true) => useQuery({ queryKey: keys.centralControl.status, queryFn: () => api.get("/api/v1/central-control"), enabled });
export const useCentralPushes = (entity: string | undefined, branchId: string | undefined, page: number, enabled = true) =>
  useQuery({ queryKey: keys.centralControl.pushes(entity, branchId, page), queryFn: () => api.get("/api/v1/central-control/pushes", { query: { entity, branchId, page, size: PUSH_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });
export const useOutletOverrides = (branchId: string | undefined, entity: string | undefined, enabled = true) =>
  useQuery({ queryKey: keys.centralControl.overrides(branchId, entity), queryFn: () => api.get("/api/v1/central-control/overrides", { query: { branchId, entity } }), enabled });
export const useCentralRecords = (entity: string, q: string) =>
  useQuery({ queryKey: keys.centralControl.records(entity, q), queryFn: () => api.get("/api/v1/central-control/records", { query: { entity, q: q || undefined } }), enabled: entity !== "" });

function useWrite<T, R>(fn: (v: T) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.centralControl.all }); } });
}

/** The id is made once per push, so a double click or a retry pushes once. */
export const usePushCentral = () => useWrite((body: { id: string; entity: string; branchIds?: string[]; note?: string }) => api.post("/api/v1/central-control/pushes", { body }));
export const useSaveOutletPolicy = () => useWrite((changes: { entity: string; field: string; allowed: boolean }[]) => api.put("/api/v1/central-control/policy", { body: { changes } }));
export const useSetOutletOverride = () => useWrite((body: { id: string; branchId: string; entity: string; entityId: string; field: string; value: string }) => api.post("/api/v1/central-control/overrides", { body }));
export const useClearOutletOverride = () => useWrite((id: string) => api.delete("/api/v1/central-control/overrides/{id}", { params: { id } }));
