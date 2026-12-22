"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { platformApi } from "@/lib/platformApi";
import { keys } from "@/lib/query/keys";
import { createCredential } from "./webauthn";

const p = keys.platform;
const PATH = "/api/v1/platform/privileged";
const AUTH = "/api/v1/platform/auth";

export const usePrivilegedOptions = () => useQuery({ queryKey: p.privilegedOptions, queryFn: () => platformApi.get(`${PATH}/options`) });
export const usePrivilegedOverview = () => useQuery({ queryKey: p.privilegedOverview, queryFn: () => platformApi.get(`${PATH}/overview`) });
export const usePrivilegedStaff = () => useQuery({ queryKey: p.privilegedStaff, queryFn: () => platformApi.get(`${PATH}/staff`) });
export const useElevations = (status: string) =>
  useQuery({ queryKey: p.privilegedElevations(status), queryFn: () => platformApi.get(`${PATH}/elevations`, { query: { status: status || undefined } }) });
export const useApprovals = (status: string) =>
  useQuery({ queryKey: p.privilegedApprovals(status), queryFn: () => platformApi.get(`${PATH}/approvals`, { query: { status: status || undefined } }) });
export const useAllKeys = () => useQuery({ queryKey: p.privilegedKeys, queryFn: () => platformApi.get(`${PATH}/keys`) });
export const useMyKeys = () => useQuery({ queryKey: p.myKeys, queryFn: () => platformApi.get(`${AUTH}/mfa/keys`) });
export const useBreakGlassEvents = () => useQuery({ queryKey: p.breakGlassEvents, queryFn: () => platformApi.get(`${PATH}/break-glass/events`) });

/** Every write changes the numbers, the lists and the change log, so the whole page's cache is refreshed. */
function useRefresh() {
  const qc = useQueryClient();
  return () => Promise.all([qc.invalidateQueries({ queryKey: p.privileged }), qc.invalidateQueries({ queryKey: p.changes }), qc.invalidateQueries({ queryKey: p.security })]);
}

type Elevation = { actionCode: string; minutes: string; reason: string };
export function useRequestElevation() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: (v: Elevation) => platformApi.post(`${PATH}/elevations`, { body: { actionCode: v.actionCode, reason: v.reason, minutes: v.minutes ? Number(v.minutes) : undefined } }),
    onSuccess: refresh,
  });
}

export function useDecideElevation() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ id, version, approve, minutes, note }: { id: string; version: number; approve: boolean; minutes: string; note: string }) =>
      platformApi.post(`${PATH}/elevations/{id}/decision`, { params: { id }, ifMatch: version, body: { approve, minutes: minutes ? Number(minutes) : undefined, note: note || undefined } }),
    onSettled: refresh,
  });
}

export function useElevationAction(kind: "cancel" | "revoke") {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ id, version }: { id: string; version: number }) =>
      kind === "cancel"
        ? platformApi.post(`${PATH}/elevations/{id}/cancel`, { params: { id }, ifMatch: version })
        : platformApi.post(`${PATH}/elevations/{id}/revoke`, { params: { id }, ifMatch: version }),
    onSettled: refresh,
  });
}

export function useRequestApproval() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: (body: { actionCode: string; subjectId: string; reason: string }) => platformApi.post(`${PATH}/approvals`, { body }),
    onSuccess: refresh,
  });
}

export function useDecideApproval() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ id, version, approve, note }: { id: string; version: number; approve: boolean; note: string }) =>
      platformApi.post(`${PATH}/approvals/{id}/decision`, { params: { id }, ifMatch: version, body: { approve, note: note || undefined } }),
    onSettled: refresh,
  });
}

export function useCancelApproval() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ id, version }: { id: string; version: number }) => platformApi.post(`${PATH}/approvals/{id}/cancel`, { params: { id }, ifMatch: version }),
    onSettled: refresh,
  });
}

export function useUpdatePrivilegedSetting() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ code, version, value }: { code: string; version: number; value: number }) =>
      platformApi.put(`${PATH}/settings/{code}`, { params: { code }, ifMatch: version, body: { value } }),
    onSettled: refresh,
  });
}

export function useUpdatePrivilegedAction() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ code, version, elevationRequired, twoPerson }: { code: string; version: number; elevationRequired: boolean; twoPerson: boolean }) =>
      platformApi.put(`${PATH}/actions/{code}`, { params: { code }, ifMatch: version, body: { elevationRequired, twoPerson } }),
    onSettled: refresh,
  });
}

/** Two steps against the server: get the options, let the browser ask the key, send what it made. */
export function useRegisterKey() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: async (label: string) => {
      const options = await platformApi.post(`${AUTH}/mfa/keys/options`);
      const made = await createCredential((options.publicKey ?? {}) as Record<string, unknown>);
      return platformApi.post(`${AUTH}/mfa/keys`, { body: { challengeId: options.challengeId ?? "", label, ...made } });
    },
    onSuccess: refresh,
  });
}

export function useRemoveKey() {
  const refresh = useRefresh();
  return useMutation({ mutationFn: (id: string) => platformApi.delete(`${AUTH}/mfa/keys/{id}`, { params: { id } }), onSettled: refresh });
}

export function useCreateBreakGlassAccount() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: (body: { email: string; fullName: string; password: string }) => platformApi.post(`${PATH}/break-glass/accounts`, { body }),
    onSuccess: refresh,
  });
}

export function useSetBreakGlassActive() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ id, active }: { id: string; active: boolean }) => platformApi.put(`${PATH}/break-glass/accounts/{id}`, { params: { id }, body: { active } }),
    onSettled: refresh,
  });
}

export function useReviewBreakGlass() {
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ id, version, note }: { id: string; version: number; note: string }) =>
      platformApi.post(`${PATH}/break-glass/events/{id}/review`, { params: { id }, ifMatch: version, body: { note } }),
    onSettled: refresh,
  });
}
