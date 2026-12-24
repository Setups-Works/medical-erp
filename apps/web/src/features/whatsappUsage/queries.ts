"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- WhatsApp usage and cost (NTF-08)

export const WHATSAPP_PAGE_SIZE = 25;

export const useWhatsAppSummary = (month: string, enabled = true) => useQuery({ queryKey: keys.whatsappUsage.summary(month), queryFn: () => api.get("/api/v1/whatsapp-usage", { query: { month } }), placeholderData: keepPreviousData, enabled });
export const useWhatsAppTemplates = (enabled = true) => useQuery({ queryKey: keys.whatsappUsage.templates, queryFn: () => api.get("/api/v1/whatsapp-usage/templates"), enabled });
export const useWhatsAppLibrary = (enabled = true) => useQuery({ queryKey: keys.whatsappUsage.library, queryFn: () => api.get("/api/v1/whatsapp-usage/library"), enabled });
export const useWhatsAppRates = (enabled = true) => useQuery({ queryKey: keys.whatsappUsage.rates, queryFn: () => api.get("/api/v1/whatsapp-usage/rates"), enabled });
export const useWhatsAppMessages = (month: string, status: string, page: number, enabled = true) =>
  useQuery({ queryKey: keys.whatsappUsage.messages(month, status, page), queryFn: () => api.get("/api/v1/whatsapp-usage/messages", { query: { month, status: status || undefined, page, size: WHATSAPP_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });

function useWrite<T, R>(fn: (v: T) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.whatsappUsage.all }); } });
}

export type TemplateBody = { id: string; name: string; language: string; category: string; status: string; rejectionReason?: string; body?: string };
/** No code adds every message that is not on the list yet. */
export const useAddFromLibrary = () => useWrite((code?: string) => api.post("/api/v1/whatsapp-usage/library", { body: { code } }));
/** The id is made once per form, so a double click or a retry adds one template. */
export const useCreateTemplate = () => useWrite((body: TemplateBody) => api.post("/api/v1/whatsapp-usage/templates", { body }));
export const useUpdateTemplate = () => useWrite(({ id, version, body }: { id: string; version: number; body: TemplateBody }) => api.put("/api/v1/whatsapp-usage/templates/{id}", { params: { id }, body, ifMatch: version }));
export const useDeleteTemplate = () => useWrite((id: string) => api.delete("/api/v1/whatsapp-usage/templates/{id}", { params: { id } }));
export const useSetRate = () => useWrite((body: { category: string; rate: string; effectiveFrom: string }) => api.put("/api/v1/whatsapp-usage/rates", { body }));
export const useSetCap = () => useWrite(({ version, body }: { version?: number; body: { monthlyMessages: number; monthlyCost: string; alertPercent: number } }) => api.put("/api/v1/whatsapp-usage/cap", { body, ifMatch: version }));
