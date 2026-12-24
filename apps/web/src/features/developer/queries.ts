"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import type { PublicApi } from "./openApi";

export type ApiKeyBody = { name: string; scopes: string[]; requestsPerMinute: number; allowedIps: string[]; expiresOn?: string };

export const useApiKeys = (enabled: boolean) => useQuery({ queryKey: keys.developer.apiKeys, queryFn: () => api.get("/api/v1/api-keys"), enabled });

function useWrite<T, R>(fn: (v: T) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.developer.all }); } });
}

export const useCreateApiKey = () => useWrite((body: ApiKeyBody) => api.post("/api/v1/api-keys", { body }));
export const useChangeApiKey = () => useWrite(({ id, version, body }: { id: string; version: number; body: ApiKeyBody }) => api.put("/api/v1/api-keys/{id}", { params: { id }, body, ifMatch: version }));
export const useRenewApiKey = () => useWrite((id: string) => api.post("/api/v1/api-keys/{id}/renew", { params: { id } }));
export const useRevokeApiKey = () => useWrite((id: string) => api.post("/api/v1/api-keys/{id}/revoke", { params: { id } }));

export type WebhookBody = { name: string; url: string; events: string[]; enabled: boolean };
export type MessageStatus = "WAITING" | "DELIVERED" | "FAILED";
/** Messages go out within seconds, so the list is read again this often while some are waiting. */
const WAITING_REFRESH_MS = 5_000;

export const useWebhooks = (enabled: boolean) => useQuery({ queryKey: keys.developer.webhooks, queryFn: () => api.get("/api/v1/webhooks"), enabled });
export const useWebhookMessages = (id: string, status: MessageStatus | "", page: number) =>
  useQuery({
    queryKey: keys.developer.webhookMessages(id, status, page),
    queryFn: () => api.get("/api/v1/webhooks/{id}/messages", { params: { id }, query: { status: status || undefined, page, size: 10 } }),
    placeholderData: keepPreviousData,
    refetchInterval: (q) => (q.state.data?.items?.some((m) => m.status === "WAITING") ? WAITING_REFRESH_MS : false),
  });
export const useCreateWebhook = () => useWrite((body: WebhookBody) => api.post("/api/v1/webhooks", { body }));
export const useChangeWebhook = () => useWrite(({ id, version, body }: { id: string; version: number; body: WebhookBody }) => api.put("/api/v1/webhooks/{id}", { params: { id }, body, ifMatch: version }));
export const useRenewWebhook = () => useWrite((id: string) => api.post("/api/v1/webhooks/{id}/renew", { params: { id } }));
export const useDeleteWebhook = () => useWrite((id: string) => api.delete("/api/v1/webhooks/{id}", { params: { id } }));
export const useTestWebhook = () => useWrite((id: string) => api.post("/api/v1/webhooks/{id}/test", { params: { id } }));
export const useResendMessage = () => useWrite(({ id, messageId }: { id: string; messageId: string }) => api.post("/api/v1/webhooks/{id}/messages/{messageId}/again", { params: { id, messageId } }));

/** The description changes only with a new version of Marunthagam. */
export const usePublicApi = (enabled: boolean) => useQuery({ queryKey: keys.developer.publicApi, queryFn: async () => (await api.get("/api/v1/developer/openapi")) as PublicApi, enabled, staleTime: Infinity });
export type MessageFilters = { webhookId: string; event: string; status: MessageStatus | "" };
export const useAllMessages = (filters: MessageFilters, page: number) =>
  useQuery({
    queryKey: keys.developer.allMessages(filters.webhookId, filters.event, filters.status, page),
    queryFn: () => api.get("/api/v1/webhooks/messages", { query: { webhookId: filters.webhookId || undefined, event: filters.event || undefined, status: filters.status || undefined, page, size: 25 } }),
    placeholderData: keepPreviousData,
    refetchInterval: (q) => (q.state.data?.items?.some((m) => m.status === "WAITING") ? WAITING_REFRESH_MS : false),
  });
