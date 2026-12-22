"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- Insider-fraud detection (SEC-05)

export const FRAUD_PAGE_SIZE = 25;
export type FraudFilter = { status?: string; rule?: string };

export const useFraudAlerts = (filter: FraudFilter, page: number, enabled = true) =>
  useQuery({ queryKey: keys.fraudAlerts.list(filter, page), queryFn: () => api.get("/api/v1/fraud-alerts", { query: { ...filter, page, size: FRAUD_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });
export const useFraudAlert = (id: string) => useQuery({ queryKey: keys.fraudAlerts.one(id), queryFn: () => api.get("/api/v1/fraud-alerts/{id}", { params: { id } }), enabled: Boolean(id) });
export const useFraudRules = (enabled = true) => useQuery({ queryKey: keys.fraudAlerts.rules, queryFn: () => api.get("/api/v1/fraud-alerts/rules"), enabled });

function useWrite<T, R>(fn: (v: T) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.fraudAlerts.all }); } });
}

export const useRunFraudCheck = () => useWrite(() => api.post("/api/v1/fraud-alerts/run"));
export const useAddFraudNote = () => useWrite(({ id, note }: { id: string; note: string }) => api.post("/api/v1/fraud-alerts/{id}/notes", { params: { id }, body: { note } }));
export const useSetFraudStatus = () => useWrite(({ id, version, status, note }: { id: string; version: number; status: string; note: string }) => api.post("/api/v1/fraud-alerts/{id}/status", { params: { id }, body: { status, note }, ifMatch: version }));
export const useSaveFraudRule = () =>
  useWrite(({ code, version, body }: { code: string; version?: number; body: { enabled: boolean; threshold: string; windowDays: number; openHour?: number; closeHour?: number } }) => api.put("/api/v1/fraud-alerts/rules/{code}", { params: { code }, body, ifMatch: version }));
