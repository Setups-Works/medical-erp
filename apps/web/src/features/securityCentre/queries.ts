"use client";

import { keepPreviousData, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { createCredential } from "@/features/platform/webauthn";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- Security centre (SEC-12) and passkeys (SEC-13)

export const SECURITY_PAGE_SIZE = 25;

export const useSecurityCentre = (enabled = true) => useQuery({ queryKey: keys.securityCentre.centre, queryFn: () => api.get("/api/v1/security-centre"), enabled });
export const usePasskeys = (enabled = true) => useQuery({ queryKey: keys.securityCentre.passkeys, queryFn: () => api.get("/api/v1/security/passkeys"), enabled });
export const useSecurityEvents = (page: number, enabled = true) =>
  useQuery({ queryKey: keys.securityCentre.events(page), queryFn: () => api.get("/api/v1/security-centre/events", { query: { page, size: SECURITY_PAGE_SIZE } }), placeholderData: keepPreviousData, enabled });

function useWrite<T, R>(fn: (v: T) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.securityCentre.all }); } });
}

/** Asks the server for options, lets the browser make the passkey, and registers it. */
export const useRegisterPasskey = () =>
  useWrite(async (label: string) => {
    const options = await api.post("/api/v1/security/passkeys/options");
    const made = await createCredential((options.publicKey ?? {}) as Record<string, unknown>);
    return api.post("/api/v1/security/passkeys", { body: { challengeId: options.challengeId ?? "", label, clientDataJSON: made.clientDataJSON, attestationObject: made.attestationObject } });
  });
export const useRemovePasskey = () => useWrite((id: string) => api.delete("/api/v1/security/passkeys/{id}", { params: { id } }));
export const useEndSession = () => useWrite((id: string) => api.delete("/api/v1/security-centre/sessions/{id}", { params: { id } }));
export const useSavePolicy = () => useWrite(({ version, body }: { version?: number; body: { alertNewDevice: boolean; alertNewNetwork: boolean; stepUpRisky: boolean } }) => api.put("/api/v1/security-centre/policy", { body, ifMatch: version }));
