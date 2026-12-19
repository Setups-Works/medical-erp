"use client";

import { useEffect, useSyncExternalStore } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { setShortcutOverrides, shortcutOverrides, watchShortcutOverrides } from "@/config/shortcuts";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";
import { useSessionUser } from "@/lib/session";

// ---------------------------------------------------------------- my own keys (MKT-08)

export const useMyShortcuts = () => useQuery({ queryKey: keys.shortcuts, queryFn: () => api.get("/api/v1/me/shortcuts"), staleTime: 5 * 60_000 });

const cacheKey = (userId: string) => `meno.shortcuts.${userId}`;

function readCache(userId: string): Map<string, string> | null {
  try {
    const raw = window.localStorage.getItem(cacheKey(userId));
    return raw ? new Map(Object.entries(JSON.parse(raw) as Record<string, string>)) : null;
  } catch {
    return null; // storage blocked or damaged: the server copy will fill in
  }
}

/**
 * Keeps the registry answering with this person's keys: mount once in the app shell. The server copy is the truth; the last
 * one is kept on this computer, per person, so the desktop app (and a counter PC that lost its network) still has the
 * person's own keys until it can ask again (MKT-08 "synced to desktop").
 */
export function useApplyMyShortcuts() {
  const mine = useMyShortcuts();
  const userId = useSessionUser()?.id;
  useEffect(() => {
    if (!userId || mine.data) return;
    const cached = readCache(userId);
    if (cached) setShortcutOverrides(cached);
  }, [userId, mine.data]);
  useEffect(() => {
    if (!mine.data) return;
    const next = new Map((mine.data.items ?? []).map((i) => [i.shortcutId ?? "", i.keys ?? ""]));
    setShortcutOverrides(next);
    if (!userId) return;
    try {
      window.localStorage.setItem(cacheKey(userId), JSON.stringify(Object.fromEntries(next)));
    } catch {
      /* storage full or blocked: nothing to keep */
    }
  }, [mine.data, userId]);
}

/** Re-renders when the person's keys change, so a list shows the keys in force. */
export function useShortcutOverrides() {
  return useSyncExternalStore(watchShortcutOverrides, shortcutOverrides, shortcutOverrides);
}

export function useSetShortcut() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, keys: combo }: { id: string; keys: string }) => api.put("/api/v1/me/shortcuts/{shortcutId}", { params: { shortcutId: id }, body: { keys: combo } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.shortcuts }),
  });
}

export function useResetShortcut() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: string) => api.delete("/api/v1/me/shortcuts/{shortcutId}", { params: { shortcutId: id } }),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.shortcuts }),
  });
}

export function useResetAllShortcuts() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: () => api.delete("/api/v1/me/shortcuts"),
    onSuccess: () => qc.invalidateQueries({ queryKey: keys.shortcuts }),
  });
}
