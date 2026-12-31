"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { isApiError } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- interest on overdue (PTY-29)

export const useInterest = (partyId: string) => useQuery({ queryKey: keys.party.interest(partyId), queryFn: () => api.get("/api/v1/parties/{id}/interest", { params: { id: partyId } }) });

export function useSetInterest(partyId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ ratePct, basis, version }: { ratePct: string; basis: string; version: number }) =>
      api.put("/api/v1/parties/{id}/interest", { params: { id: partyId }, body: { ratePct: ratePct || undefined, basis: basis || undefined }, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.party.interest(partyId) }),
  });
}

/** The report is refused (422) while the setting is off or no rate is set; the card shows that as a quiet note, not an error. */
export const useInterestReport = (customerId: string, enabled: boolean) =>
  useQuery({ queryKey: keys.party.interestReport(customerId), queryFn: () => api.get("/api/v1/customers/{customerId}/interest", { params: { customerId } }), enabled, retry: false });

// ---------------------------------------------------------------- one party in both roles (PTY-25)

/** 404 means "not linked", which is an answer and not a failure. */
export const useRoleLink = (partyId: string) =>
  useQuery({
    queryKey: keys.party.roleLink(partyId),
    queryFn: async () => {
      try {
        return await api.get("/api/v1/parties/{id}/role-link", { params: { id: partyId } });
      } catch (e) {
        if (isApiError(e) && e.status === 404) return null;
        throw e;
      }
    },
  });

export function useCreateRoleLink(partyId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { supplierId: string; customerId: string }) => api.post("/api/v1/party-role-links", { body }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.party.roleLink(partyId) }),
  });
}

export function useRemoveRoleLink(partyId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api.delete("/api/v1/party-role-links/{id}", { params: { id } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.party.roleLink(partyId) }),
  });
}

export const useNetPosition = (partyId: string, enabled: boolean) =>
  useQuery({ queryKey: keys.party.netPosition(partyId), queryFn: () => api.get("/api/v1/parties/{id}/net-position", { params: { id: partyId } }), enabled, retry: false });
