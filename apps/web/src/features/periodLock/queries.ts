"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- period lock (PLT-23)

export const usePeriodLocks = (company: string, status: string, enabled = true) =>
  useQuery({ queryKey: keys.periodLocks.list(company, status), queryFn: () => api.get("/api/v1/period-locks", { query: { companyId: company || undefined, status: status || undefined } }), enabled });

function useWrite<T>(fn: (v: T) => Promise<unknown>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => qc.invalidateQueries({ queryKey: keys.periodLocks.all }) });
}

export const useLockPeriod = () => useWrite((body: { companyId: string; fromDate: string; toDate: string; note?: string }) => api.post("/api/v1/period-locks", { body }));
export const useUnlockPeriod = () => useWrite(({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/period-locks/{id}/unlock", { params: { id }, body: { reason }, ifMatch: version }));
