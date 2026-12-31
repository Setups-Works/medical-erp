"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { CustomerGroupRequest, OpeningBalanceRequest, PartyDiscountsRequest, PartyTransportDefaultsRequest } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- customer groups and opening balances (PTY-12, PTY-10)

export const useCustomerGroups = (enabled: boolean) => useQuery({ queryKey: keys.customerGroups, queryFn: () => api.get("/api/v1/customer-groups"), enabled });

export const useCustomerGroupOptions = (enabled: boolean) => useQuery({ queryKey: keys.customerGroupOptions, queryFn: () => api.get("/api/v1/customer-groups/options"), enabled });

export const usePartyTerms = (id: string) => useQuery({ queryKey: keys.partyTerms(id), queryFn: () => api.get("/api/v1/parties/{id}/terms", { params: { id } }), enabled: id !== "" });

export function useSaveCustomerGroup() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, body, version }: { id?: string; body: CustomerGroupRequest; version: number }) =>
      id ? api.put("/api/v1/customer-groups/{id}", { params: { id }, body, ifMatch: version }) : api.post("/api/v1/customer-groups", { body }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.customerGroups }),
  });
}

export function useSetOpeningBalance(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, version }: { body: OpeningBalanceRequest; version: number }) => api.put("/api/v1/parties/{id}/opening-balance", { params: { id }, body, ifMatch: version }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.partyTerms(id) }),
  });
}

export function useSetPartyGroup(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ groupId, version }: { groupId: string | undefined; version: number }) => api.put("/api/v1/parties/{id}/group", { params: { id }, body: { groupId }, ifMatch: version }),
    onSettled: () => Promise.all([qc.invalidateQueries({ queryKey: keys.partyTerms(id) }), qc.invalidateQueries({ queryKey: keys.customerGroups })]),
  });
}

export function useSetPartyDiscounts(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, version }: { body: PartyDiscountsRequest; version: number }) => api.put("/api/v1/parties/{id}/discounts", { params: { id }, body, ifMatch: version }),
    onSettled: () => qc.invalidateQueries({ queryKey: keys.partyTerms(id) }),
  });
}

// ---------------------------------------------------------------- default transport (PTY-26)

export const usePartyTransport = (id: string) => useQuery({ queryKey: keys.partyTransport(id), queryFn: () => api.get("/api/v1/parties/{id}/transport-defaults", { params: { id } }), enabled: id !== "" });

export function useSetPartyTransport(id: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, version }: { body: PartyTransportDefaultsRequest; version: number }) => api.put("/api/v1/parties/{id}/transport-defaults", { params: { id }, body, ifMatch: version }),
    // The party's own version moved too, so the terms card (same version) reloads with it.
    onSettled: () => Promise.all([qc.invalidateQueries({ queryKey: keys.partyTransport(id) }), qc.invalidateQueries({ queryKey: keys.partyTerms(id) })]),
  });
}
