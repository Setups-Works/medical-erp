"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- contra vouchers (PTY-25) and interest notes (PTY-29)

type Kind = "CONTRA" | "INTEREST_NOTE";

export const useAdjustments = (kind: Kind, customerId: string, enabled = true) =>
  useQuery({
    queryKey: keys.party.adjustments(kind, customerId),
    queryFn: () => api.get("/api/v1/accounting/party-adjustments", { query: { kind, customerId } }),
    enabled,
    retry: false,
  });

/** 404 / 422 (not linked, setting off) are answers shown as a quiet note; the card decides. */
export const useContraAvailable = (partyId: string, enabled: boolean) =>
  useQuery({ queryKey: keys.party.contraAvailable(partyId), queryFn: () => api.get("/api/v1/accounting/party-adjustments/contra-available", { query: { partyId } }), enabled, retry: false });

function useRefresh(customerId: string, partyId: string) {
  const qc = useQueryClient();
  return () =>
    Promise.all([
      qc.invalidateQueries({ queryKey: keys.party.adjustments("CONTRA", customerId) }),
      qc.invalidateQueries({ queryKey: keys.party.adjustments("INTEREST_NOTE", customerId) }),
      qc.invalidateQueries({ queryKey: keys.party.contraAvailable(partyId) }),
      qc.invalidateQueries({ queryKey: keys.party.netPosition(partyId) }),
      qc.invalidateQueries({ queryKey: keys.party.interestReport(customerId) }),
    ]);
}

export function usePostContra(customerId: string, partyId: string) {
  const refresh = useRefresh(customerId, partyId);
  return useMutation({
    mutationFn: ({ amount, narration, idempotencyKey }: { amount: string; narration: string; idempotencyKey: string }) =>
      api.post("/api/v1/accounting/party-adjustments/contra", { body: { partyId, amount, narration: narration || undefined }, idempotencyKey }),
    onSuccess: refresh,
  });
}

export function useIssueInterestNote(customerId: string) {
  const refresh = useRefresh(customerId, customerId);
  return useMutation({
    mutationFn: ({ idempotencyKey }: { idempotencyKey: string }) => api.post("/api/v1/accounting/party-adjustments/interest-notes", { body: { customerId }, idempotencyKey }),
    onSuccess: refresh,
  });
}

export function useReverseAdjustment(customerId: string, partyId: string) {
  const refresh = useRefresh(customerId, partyId);
  return useMutation({
    mutationFn: ({ id, reason }: { id: string; reason: string }) => api.post("/api/v1/accounting/party-adjustments/{id}/reverse", { params: { id }, body: { reason } }),
    onSuccess: refresh,
  });
}
