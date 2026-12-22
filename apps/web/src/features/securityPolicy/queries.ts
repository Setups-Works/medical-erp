"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- Tenant security policies (PLT-35) and field protection (PLT-36)

export const useSecurityPolicy = (enabled = true) => useQuery({ queryKey: keys.securityPolicy.policy, queryFn: () => api.get("/api/v1/security-policy"), enabled });
export const useDataProtection = (enabled = true) => useQuery({ queryKey: keys.securityPolicy.protection, queryFn: () => api.get("/api/v1/security-policy/data-protection"), enabled });

function useWrite<T, R>(fn: (v: T) => Promise<R>) {
  const qc = useQueryClient();
  return useMutation({ mutationFn: fn, onSettled: () => { void qc.invalidateQueries({ queryKey: keys.securityPolicy.all }); } });
}

export type PolicyBody = { minPasswordLength: number; requireUpper: boolean; requireLower: boolean; requireDigit: boolean; requireSymbol: boolean; idleMinutes: number; sessionMaxHours: number; mfaRoles: string[]; mfaGraceDays: number; bindCounterDevices: boolean };
/** First save has no version; later saves send the one they loaded. */
export const useSavePolicy = () => useWrite(({ version, body }: { version?: number; body: PolicyBody }) => api.put("/api/v1/security-policy", { body, ifMatch: version }));
export const useRotateKeys = () => useWrite(() => api.post("/api/v1/security-policy/data-protection/rotate"));
