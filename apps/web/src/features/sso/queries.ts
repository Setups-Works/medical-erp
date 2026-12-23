"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- single sign-on (PLT-33, PLT-34)

export const useSsoSettings = (enabled: boolean) => useQuery({ queryKey: keys.sso.settings, queryFn: () => api.get("/api/v1/admin/sso"), enabled });
/** The roles staff can be given, from the server. */
export const useSsoRoles = (enabled: boolean) => useQuery({ queryKey: keys.sso.roles, queryFn: () => api.get("/api/v1/admin/users/options"), enabled });

function useWrite<T, R>(fn: (v: T) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.sso.settings }); } });
}

export type SsoInput = { protocol: string; enabled: boolean; enforced: boolean; justInTime: boolean; defaultRole?: string; allowedDomains: string[]; oidcIssuer?: string; oidcClientId?: string; oidcClientSecret?: string; samlEntityId?: string; samlSsoUrl?: string; samlCertificate?: string };

export const useSaveSso = () => useWrite(({ version, body }: { version?: number; body: SsoInput }) => api.put("/api/v1/admin/sso", { body, ifMatch: version }));
export const useCreateScimToken = () => useWrite(() => api.post("/api/v1/admin/sso/scim-tokens"));
export const useRevokeScimToken = () => useWrite((id: string) => api.delete("/api/v1/admin/sso/scim-tokens/{id}", { params: { id } }));
