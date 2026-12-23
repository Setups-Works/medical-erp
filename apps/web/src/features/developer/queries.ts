"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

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
