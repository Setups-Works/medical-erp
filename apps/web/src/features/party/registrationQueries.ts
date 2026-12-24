"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { PartyCreateRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

export const REGISTRATION_PAGE_SIZE = 25;
type CreateRequest = Parameters<typeof api.post<"/api/v1/party-registrations">>[1];

/** Customer types for a link and what the person may do (send, approve). */
export const useRegistrationOptions = () => useQuery({ queryKey: keys.partyRegistrations.options, queryFn: () => api.get("/api/v1/party-registrations/options"), staleTime: 5 * 60_000 });

export const useRegistrations = (status: string, q: string, page: number, enabled: boolean) =>
  useQuery({
    queryKey: keys.partyRegistrations.list(status, q, page),
    queryFn: () => api.get("/api/v1/party-registrations", { query: { status: status || undefined, q: q || undefined, page, size: REGISTRATION_PAGE_SIZE } }),
    enabled,
    placeholderData: keepPreviousData,
  });

export const useRegistration = (id: string) => useQuery({ queryKey: keys.partyRegistrations.detail(id), queryFn: () => api.get("/api/v1/party-registrations/{id}", { params: { id } }), enabled: Boolean(id) });

function useRefresh() {
  const qc = useQueryClient();
  return () => qc.invalidateQueries({ queryKey: keys.partyRegistrations.all });
}

/** Makes a link; the answer holds the link itself, shown once. */
export function useCreateRegistration() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: (body: NonNullable<CreateRequest>["body"]) => api.post("/api/v1/party-registrations", { body }),
    onSuccess: refresh,
  });
}

export function useRevokeRegistration() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: ({ id, version }: { id: string; version: number }) => api.post("/api/v1/party-registrations/{id}/revoke", { params: { id }, ifMatch: version }), onSettled: refresh });
}

/** Approving creates the customer, so the customer lists are stale too. */
export function useApproveRegistration() {
  const refresh = useRefresh();
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, version }: { id: string; version: number }) => api.post("/api/v1/party-registrations/{id}/approve", { params: { id }, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.party.all }),
    onSettled: refresh,
  });
}

export function useRejectRegistration() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: ({ id, version, reason }: { id: string; version: number; reason: string }) => api.post("/api/v1/party-registrations/{id}/reject", { params: { id }, body: { reason }, ifMatch: version }), onSettled: refresh });
}

/** The party's form (no sign-in): the token in the link is the key. */
export const usePublicRegistrationForm = (token: string) =>
  useQuery({ queryKey: keys.partyRegistrations.publicForm(token), queryFn: () => api.get("/api/v1/public/party-registration/{token}", { params: { token } }), enabled: Boolean(token), retry: false });

export const useSubmitPublicRegistration = (token: string) =>
  useMutation({ mutationFn: (body: PartyCreateRequest) => api.post("/api/v1/public/party-registration/{token}", { params: { token }, body }) });
