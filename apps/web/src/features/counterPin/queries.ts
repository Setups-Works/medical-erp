"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { createApiClient, type TokenResponse } from "@marunthagam/api-client";
import { env } from "@/config/env";
import { api } from "@/lib/api";
import { deviceBridge } from "@/lib/desktopDevice";
import { keys } from "@/lib/query/keys";
import { sessionStore } from "@/lib/session";
import { counterLock, languageHold } from "@/stores/counterLock";

/** How long the idle lock waits to hear whether this person has a PIN before signing out instead. */
const STATUS_TIMEOUT_MS = 5_000;

export const useMyCounterPin = (enabled = true) =>
  useQuery({ queryKey: keys.counterPin, queryFn: () => api.get("/api/v1/me/counter-pin"), enabled });

/** Asked when the computer goes idle: may this screen be locked, or must it sign out? */
export async function canUnlockWithPin(): Promise<boolean> {
  try {
    if (!(await deviceBridge()?.device.get())) return false;
    const status = await api.get("/api/v1/me/counter-pin", { signal: AbortSignal.timeout(STATUS_TIMEOUT_MS) });
    return status.set === true && status.allowed === true;
  } catch {
    return false;
  }
}

export function useSetCounterPin() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { password: string; pin: string }) => api.put("/api/v1/me/counter-pin", { body }),
    onSuccess: (status) => qc.setQueryData(keys.counterPin, status),
  });
}

export function useRemoveCounterPin() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: { password: string }) => api.post("/api/v1/me/counter-pin/remove", { body }),
    onSuccess: (status) => qc.setQueryData(keys.counterPin, status),
  });
}

/** People of this business who can be switched to; only a registered counter computer may ask. */
export const useCounterPeople = (enabled: boolean) =>
  useQuery({ queryKey: keys.counterPeople, queryFn: () => api.get("/api/v1/auth/switch-users"), enabled, staleTime: 0, retry: false });

/**
 * Takes over a new session without leaving the page, so the bill being made stays. The next person's permissions are
 * read before the session changes: a moment without them would draw the page from nothing.
 */
function useAdoptSession() {
  const qc = useQueryClient();
  return async (tokens: TokenResponse) => {
    const userId = tokens.user?.id;
    const someoneElse = sessionStore.get()?.user?.id !== userId;
    if (someoneElse) {
      languageHold.set(qc.getQueryData<{ language?: string }>(keys.myLanguage)?.language ?? languageHold.get());
      const asNext = createApiClient({ baseUrl: env.apiBaseUrl, getAccessToken: () => tokens.accessToken ?? null, onSession: () => undefined, refreshOnUnauthorized: false });
      const me = await asNext.get("/api/v1/auth/me").catch(() => undefined);
      qc.removeQueries({ type: "inactive" });
      if (me) qc.setQueryData([...keys.me, userId ?? ""], me);
    }
    sessionStore.set(tokens);
    qc.setQueryData(keys.session, tokens);
    counterLock.unlock();
    if (someoneElse) {
      const kept = [keys.session[0], keys.myLanguage[0]] as readonly unknown[];
      void qc.invalidateQueries({ predicate: (q) => !kept.includes(q.queryKey[0]) && !(q.queryKey[0] === keys.me[0] && q.queryKey[1] === keys.me[1]) });
    }
  };
}

export function useSwitchUser() {
  const adopt = useAdoptSession();
  return useMutation({
    mutationFn: async (body: { userId: string; pin: string }) => adopt(await api.post("/api/v1/auth/switch-user", { body })),
  });
}

/** The signed-in person unlocking with their password: an ordinary sign-in. */
export function useUnlockWithPassword() {
  const adopt = useAdoptSession();
  return useMutation({
    mutationFn: async (body: { identifier: string; password: string }) => adopt(await api.post("/api/v1/auth/login", { body })),
  });
}
