"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { PartyTaxRequest } from "@meno/api-client";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

/** Income-tax and MSME details (PTY-22, PTY-23). The ETag is the party's version. */
export const useTax = (partyId: string) => useQuery({ queryKey: keys.party.tax(partyId), queryFn: () => api.get("/api/v1/parties/{id}/tax", { params: { id: partyId } }) });

export function useSetTax(partyId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ body, version }: { body: PartyTaxRequest; version: number }) => api.put("/api/v1/parties/{id}/tax", { params: { id: partyId }, body, ifMatch: version }),
    // The party's own page shows its version and GSTIN too.
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.party.all }),
  });
}

/** Payment reminders (PTY-21). `version` is the rule's version; leave it out while there is none. */
export const useReminders = (partyId: string) => useQuery({ queryKey: keys.party.reminders(partyId), queryFn: () => api.get("/api/v1/parties/{id}/reminders", { params: { id: partyId } }) });

export function useSetReminders(partyId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ daysBefore, viaInApp, viaSms, version }: { daysBefore: number[]; viaInApp: boolean; viaSms: boolean; version?: number }) =>
      api.put("/api/v1/parties/{id}/reminders", { params: { id: partyId }, body: { daysBefore, viaInApp, viaSms }, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.party.reminders(partyId) }),
  });
}

export function useClearReminders(partyId: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (version: number) => api.delete("/api/v1/parties/{id}/reminders", { params: { id: partyId }, ifMatch: version }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.party.reminders(partyId) }),
  });
}

/** The MSME payables report; a 422 means the tenant setting is off, which the card treats as "hidden". */
export const useMsmePayables = (enabled: boolean) =>
  useQuery({ queryKey: keys.party.msmePayables, queryFn: () => api.get("/api/v1/reports/msme-payables", {}), enabled, retry: false });
