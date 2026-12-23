"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- AI assistant (AIA-01, AIA-08, AIA-10)

export const useAssistantHome = (enabled: boolean) => useQuery({ queryKey: keys.assistant.home, queryFn: () => api.get("/api/v1/assistant"), enabled });
export const useAssistantConversation = (id: string) => useQuery({ queryKey: keys.assistant.conversation(id), queryFn: () => api.get("/api/v1/assistant/conversations/{id}", { params: { id } }), enabled: id !== "" });
export const useAssistantSettings = (enabled: boolean) => useQuery({ queryKey: keys.assistant.settings, queryFn: () => api.get("/api/v1/admin/assistant/settings"), enabled });

function useWrite<T, R>(fn: (v: T) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.assistant.all }); } });
}

/** The key is made once per question, so a retry gives the same answer and isn't counted twice. */
export const useAsk = () => useWrite(({ conversationId, key, text, branchId }: { conversationId: string; key: string; text: string; branchId?: string }) =>
  api.post("/api/v1/assistant/conversations/{id}/messages", { params: { id: conversationId }, body: { text, branchId }, idempotencyKey: key }));
export const useRateAnswer = () => useWrite(({ id, rating }: { id: string; rating: number }) => api.put("/api/v1/assistant/messages/{id}/rating", { params: { id }, body: { rating } }));
export const useHideConversation = () => useWrite((id: string) => api.delete("/api/v1/assistant/conversations/{id}", { params: { id } }));
export const useSaveAssistantSettings = () => useWrite(({ version, body }: { version?: number; body: { enabled: boolean; acceptNoticeVersion?: string; sendPartyNames: boolean; dailyQuota?: number } }) =>
  api.put("/api/v1/admin/assistant/settings", { body, ifMatch: version }));

// ---------------------------------------------------------------- store documents (AIA-12)

export const useAssistantDocuments = (enabled: boolean) => useQuery({ queryKey: keys.assistant.documents, queryFn: () => api.get("/api/v1/admin/assistant/documents"), enabled });
export const useDocumentSearch = (query: string) => useQuery({ queryKey: keys.assistant.documentSearch(query), queryFn: () => api.get("/api/v1/admin/assistant/documents/search", { query: { query } }), enabled: query !== "" });
export const useSetDocumentSearch = () => useWrite((enabled: boolean) => api.put("/api/v1/admin/assistant/documents/search-setting", { body: { enabled } }));
export const useAddDocument = () => useWrite(({ file, title }: { file: File; title: string }) => {
  const formData = new FormData();
  formData.append("file", file);
  if (title) formData.append("title", title);
  return api.post("/api/v1/admin/assistant/documents", { formData });
});
export const useRenameDocument = () => useWrite(({ id, title, version }: { id: string; title: string; version: number }) => api.put("/api/v1/admin/assistant/documents/{id}", { params: { id }, body: { title, version } }));
export const useRemoveDocument = () => useWrite((id: string) => api.delete("/api/v1/admin/assistant/documents/{id}", { params: { id } }));
