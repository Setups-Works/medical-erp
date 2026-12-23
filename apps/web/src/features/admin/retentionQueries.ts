"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const useRetention = () => useQuery({ queryKey: keys.retention, queryFn: () => api.get("/api/v1/compliance/retention") });

function useChange<V>(run: (v: V) => Promise<unknown>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: run, onSettled: () => qc.invalidateQueries({ queryKey: keys.retention }) });
}

export const useSaveRetention = () =>
  useChange((v: { code: string; keepYears: number; legalHold: boolean }) =>
    api.put("/api/v1/compliance/retention/policies/{code}", { params: { code: v.code }, body: { keepYears: v.keepYears, legalHold: v.legalHold } }),
  );

export const useOpenDeletion = () => useChange((v: { customerId: string; note?: string }) => api.post("/api/v1/compliance/retention/requests", { body: v }));

export const useDecideDeletion = () =>
  useChange((v: { id: string; done: boolean; note?: string }) =>
    api.post("/api/v1/compliance/retention/requests/{id}/decision", { params: { id: v.id }, body: { done: v.done, note: v.note } }),
  );
