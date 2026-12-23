"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- Dose reminders (NTF-06)

export const DOSE_PAGE_SIZE = 20;

export const useDosePlans = (q: string, page: number, enabled: boolean) =>
  useQuery({ queryKey: keys.dose.list(q, page), queryFn: () => api.get("/api/v1/crm/dose-reminders", { query: { q: q || undefined, page, size: DOSE_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });
export const useDoseSettings = (enabled: boolean) => useQuery({ queryKey: keys.dose.settings, queryFn: () => api.get("/api/v1/crm/dose-reminders/settings"), enabled });
export const useDoseSuggestions = (partyId: string) => useQuery({ queryKey: keys.dose.suggestions(partyId), queryFn: () => api.get("/api/v1/crm/dose-reminders/suggestions", { query: { partyId } }), enabled: partyId !== "" });
export const useDoseMessages = (id: string) => useQuery({ queryKey: keys.dose.messages(id), queryFn: () => api.get("/api/v1/crm/dose-reminders/{id}/messages", { params: { id } }), enabled: id !== "" });

function useWrite<T, R>(fn: (v: T) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.dose.all }); } });
}

export const useSaveDoseSettings = () => useWrite((body: { enabled: boolean; template?: string; nameMedicine: boolean }) => api.put("/api/v1/crm/dose-reminders/settings", { body }));
export const useCreateDosePlan = () => useWrite((body: { id: string; partyId: string; medicine: string; times: string[]; startDate?: string; endDate: string; consent: boolean; consentGivenBy: string }) => api.post("/api/v1/crm/dose-reminders", { body }));
export const useChangeDosePlan = () => useWrite(({ id, version, body }: { id: string; version: number; body: { medicine: string; times: string[]; endDate: string; active: boolean } }) => api.put("/api/v1/crm/dose-reminders/{id}", { params: { id }, body, ifMatch: version }));
export const useWithdrawDose = () => useWrite((id: string) => api.post("/api/v1/crm/dose-reminders/{id}/withdraw", { params: { id } }));
