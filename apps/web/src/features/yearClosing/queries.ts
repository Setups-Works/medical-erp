"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- financial year closing (PLT-04)

export const useFinancialYears = (enabled = true) => useQuery({ queryKey: keys.yearClosing.years, queryFn: () => api.get("/api/v1/year-closing/years"), enabled });
export const useYearClosing = (id: string | null) => useQuery({ queryKey: keys.yearClosing.one(id ?? ""), queryFn: () => api.get("/api/v1/year-closing/years/{id}/closing", { params: { id: id ?? "" } }), enabled: Boolean(id) });

function useWrite<T>(fn: (v: T) => Promise<unknown>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.yearClosing.all }); void qc.invalidateQueries({ queryKey: keys.periodLocks.all }); } });
}

export const useStartNextYear = () => useWrite((companyId: string) => api.post("/api/v1/year-closing/years", { body: { companyId } }));
export const useCloseYear = () => useWrite(({ id, version, note }: { id: string; version: number; note?: string }) => api.post("/api/v1/year-closing/years/{id}/close", { params: { id }, body: { note }, ifMatch: version }));
export const useReopenYear = () => useWrite(({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/year-closing/years/{id}/reopen", { params: { id }, body: { reason }, ifMatch: version }));
