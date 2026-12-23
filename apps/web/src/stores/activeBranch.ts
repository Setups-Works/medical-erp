"use client";

import { useSyncExternalStore } from "react";

/**
 * The branch picked after sign-in. Browser-only preference (no API call): it narrows the dashboard lists that already
 * take a branch. It grants nothing; the server still checks every request.
 */
const KEY = "meno.activeBranch";
/** Stored when the person chose to see every branch, so they are not asked again. */
export const ALL_BRANCHES = "all";
const listeners = new Set<() => void>();

const subscribe = (listener: () => void) => {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
};

export function setActiveBranch(id: string | undefined) {
  if (id) localStorage.setItem(KEY, id);
  else localStorage.removeItem(KEY);
  listeners.forEach((l) => l());
}

export const useStoredBranch = () =>
  useSyncExternalStore(
    subscribe,
    () => localStorage.getItem(KEY) ?? undefined,
    () => undefined,
  );
