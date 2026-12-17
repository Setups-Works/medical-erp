"use client";

import { useEffect, useSyncExternalStore } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { setShortcutOverrides, shortcutOverrides, watchShortcutOverrides } from "@/config/shortcuts";
import { api } from "@/lib/api";
import { keys } from "@/lib/query/keys";

// ---------------------------------------------------------------- my own keys (MKT-08)

export const useMyShortcuts = () => useQuery({ queryKey: keys.shortcuts, queryFn: () => api.get("/api/v1/me/shortcuts"), staleTime: 5 * 60_000 });

/** Keeps the registry answering with this person's keys: mount once in the app shell. */
export function useApplyMyShortcuts() {
  const mine = useMyShortcuts();
  useEffect(() => {
    if (mine.data) setShortcutOverrides(new Map((mine.data.items ?? []).map((i) => [i.shortcutId ?? "", i.keys ?? ""])));
  }, [mine.data]);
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
