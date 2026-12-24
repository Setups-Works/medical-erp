"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import type { PlatformSession } from "@marunthagam/api-client";
import type { FlagCreate, FlagEdit, PlatformLogin, ReleaseCreate } from "@marunthagam/validation";
import { platformApi } from "@/lib/platformApi";
import { keys } from "@/lib/query/keys";
import { platformSession } from "./session";

const p = keys.platform;

/** Stores the staff session when the server gave a token; a first step that waits for a key gives none. */
function useAcceptSession() {
  const qc = useQueryClient();
  return (session: PlatformSession) => {
    if (!session.accessToken) return;
    // A different staff member may sign in on the same tab: drop the previous one's cached lists.
    qc.removeQueries({ queryKey: ["platform"] });
    platformSession.set(session);
  };
}

export function usePlatformLogin() {
  const accept = useAcceptSession();
  return useMutation({
    mutationFn: (body: PlatformLogin) => platformApi.post("/api/v1/platform/auth/login", { body }),
    onSuccess: accept,
  });
}

/** Second step of a staff sign-in: the hardware key's answer to the challenge. */
export function usePlatformMfaVerify() {
  const accept = useAcceptSession();
  return useMutation({
    mutationFn: (body: { challengeId: string; credentialId: string; clientDataJSON: string; authenticatorData: string; signature: string }) =>
      platformApi.post("/api/v1/platform/auth/mfa/verify", { body }),
    onSuccess: accept,
  });
}

/** The emergency account (SEC-06): needs a reason; every use is alerted and reviewed. */
export function usePlatformBreakGlass() {
  const accept = useAcceptSession();
  return useMutation({
    mutationFn: (body: { email: string; password: string; reason: string }) => platformApi.post("/api/v1/platform/auth/break-glass", { body }),
    onSuccess: accept,
  });
}

export function usePlatformSignOut() {
  const qc = useQueryClient();
  return () => {
    platformSession.signOut();
    qc.removeQueries({ queryKey: ["platform"] });
  };
}

export const useReferenceDatasets = () =>
  useQuery({ queryKey: p.datasets, queryFn: () => platformApi.get("/api/v1/platform/reference-data") });

export const useReferenceLoads = (code: string, enabled: boolean) =>
  useQuery({
    queryKey: p.loads(code),
    queryFn: () => platformApi.get("/api/v1/platform/reference-data/{code}/loads", { params: { code } }),
    enabled,
  });

export type ReferenceUpload = { code: string; file: File; sourceDate: string; replaceAnyway: boolean };

/** Refused files are recorded too, so the history refreshes on error as well as on success. */
export function useLoadReferenceFile() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ code, file, sourceDate, replaceAnyway }: ReferenceUpload) => {
      const formData = new FormData();
      formData.append("file", file);
      return platformApi.post("/api/v1/platform/reference-data/{code}/loads", {
        params: { code },
        query: { sourceDate, replaceAnyway },
        formData,
      });
    },
    onSettled: (_data, _error, vars) =>
      Promise.all([qc.invalidateQueries({ queryKey: p.datasets }), qc.invalidateQueries({ queryKey: p.loads(vars.code) })]),
  });
}

// ---------------------------------------------------------------- flags, channels, desktop releases (PLT-39)
const PATH = "/api/v1/platform/releases";

export const useReleaseOptions = () => useQuery({ queryKey: p.releaseOptions, queryFn: () => platformApi.get(`${PATH}/options`), staleTime: 5 * 60_000 });

export const useFlags = () => useQuery({ queryKey: p.flags, queryFn: () => platformApi.get(`${PATH}/flags`) });

export const useFlagOverrides = (code: string, enabled: boolean) =>
  useQuery({ queryKey: p.overrides(code), queryFn: () => platformApi.get(`${PATH}/flags/{code}/tenants`, { params: { code } }), enabled });

export const useTenantSearch = (q: string, enabled = true) =>
  useQuery({ queryKey: p.tenants(q), queryFn: () => platformApi.get(`${PATH}/tenants`, { query: { q: q || undefined } }), enabled });

export const useDesktopReleases = () => useQuery({ queryKey: p.desktopReleases, queryFn: () => platformApi.get(`${PATH}/desktop-releases`) });

export const useChanges = () => useQuery({ queryKey: p.changes, queryFn: () => platformApi.get(`${PATH}/changes`) });

/** Every write changes the change log, so it is refreshed with whatever the write touched. */
function useRefresh(...keysToRefresh: (readonly unknown[])[]) {
  const qc = useQueryClient();
  return () => Promise.all([p.changes, ...keysToRefresh].map((queryKey) => qc.invalidateQueries({ queryKey })));
}

export function useCreateFlag() {
  const refresh = useRefresh(p.flags);
  return useMutation({ mutationFn: (body: FlagCreate) => platformApi.post(`${PATH}/flags`, { body }), onSuccess: refresh });
}

/** Sends the version the flag was read at as If-Match. Also refreshes on a failed save: a 409 means someone changed it. */
export function useUpdateFlag() {
  const refresh = useRefresh(p.flags);
  return useMutation({
    mutationFn: ({ code, version, body }: { code: string; version: number; body: FlagEdit }) =>
      platformApi.put(`${PATH}/flags/{code}`, { params: { code }, body, ifMatch: version }),
    onSettled: refresh,
  });
}

export function useSetOverride() {
  const qc = useQueryClient();
  const refresh = useRefresh(p.flags);
  return useMutation({
    mutationFn: ({ code, tenantId, enabled }: { code: string; tenantId: string; enabled: boolean }) =>
      platformApi.put(`${PATH}/flags/{code}/tenants/{tenantId}`, { params: { code, tenantId }, body: { enabled } }),
    onSuccess: async (_r, v) => {
      await qc.invalidateQueries({ queryKey: p.overrides(v.code) });
      await refresh();
    },
  });
}

export function useClearOverride() {
  const qc = useQueryClient();
  const refresh = useRefresh(p.flags);
  return useMutation({
    mutationFn: ({ code, tenantId }: { code: string; tenantId: string }) =>
      platformApi.delete(`${PATH}/flags/{code}/tenants/{tenantId}`, { params: { code, tenantId } }),
    onSuccess: async (_r, v) => {
      await qc.invalidateQueries({ queryKey: p.overrides(v.code) });
      await refresh();
    },
  });
}

export function useSetChannel() {
  const qc = useQueryClient();
  const refresh = useRefresh();
  return useMutation({
    mutationFn: ({ tenantId, channel }: { tenantId: string; channel: string }) =>
      platformApi.put(`${PATH}/tenants/{tenantId}/channel`, { params: { tenantId }, body: { channel } }),
    onSettled: async () => {
      await qc.invalidateQueries({ queryKey: ["platform", "releases", "tenants"] });
      await refresh();
    },
  });
}

export function useCreateRelease() {
  const refresh = useRefresh(p.desktopReleases);
  return useMutation({ mutationFn: (body: ReleaseCreate) => platformApi.post(`${PATH}/desktop-releases`, { body }), onSuccess: refresh });
}

type ReleaseMove = { id: string; version: number };

/** Advance, halt and resume send the release's version; a 409 refreshes the list so the row shows what changed. */
export function useAdvanceRelease() {
  const refresh = useRefresh(p.desktopReleases);
  return useMutation({
    mutationFn: ({ id, version }: ReleaseMove) => platformApi.post(`${PATH}/desktop-releases/{id}/advance`, { params: { id }, ifMatch: version }),
    onSettled: refresh,
  });
}

export function useHaltRelease() {
  const refresh = useRefresh(p.desktopReleases);
  return useMutation({
    mutationFn: ({ id, version, reason }: ReleaseMove & { reason: string }) =>
      platformApi.post(`${PATH}/desktop-releases/{id}/halt`, { params: { id }, body: { reason }, ifMatch: version }),
    onSettled: refresh,
  });
}

export function useResumeRelease() {
  const refresh = useRefresh(p.desktopReleases);
  return useMutation({
    mutationFn: ({ id, version }: ReleaseMove) => platformApi.post(`${PATH}/desktop-releases/{id}/resume`, { params: { id }, ifMatch: version }),
    onSettled: refresh,
  });
}
