"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- SMS integration (NTF-04)

/** Status, settings, templates and recent results. Needs notification.sms.view; the API checks it. */
export const useSms = (enabled = true) => useQuery({ queryKey: keys.sms.all, queryFn: () => api.get("/api/v1/sms"), enabled });

function useWrite<T>(fn: (v: T) => Promise<unknown>) {
  const qc = useQueryClient();
  // Also after a failed save: a 409 means it changed under us, so the screen should see the new version.
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.sms.all }); } });
}

export const useSaveSmsSettings = () => useWrite(({ version, ...body }: { version: number; enabled: boolean; senderId?: string; entityId?: string }) => api.put("/api/v1/sms/settings", { body, ifMatch: version }));

export type TemplateInput = { purpose: string; name: string; dltTemplateId: string; category: string; body: string; active: boolean };
export const useSaveSmsTemplate = () =>
  useWrite(({ id, version, body }: { id?: string; version?: number; body: TemplateInput }) => (id ? api.put("/api/v1/sms/templates/{id}", { params: { id }, body, ifMatch: version ?? 0 }) : api.post("/api/v1/sms/templates", { body })));

export function useSendSmsTest() {
  const qc = useQueryClient();
  return useMutation({ mutationFn: (body: { templateId: string; to: string }) => api.post("/api/v1/sms/test", { body }), onSettled: () => { void qc.invalidateQueries({ queryKey: keys.sms.all }); } });
}
