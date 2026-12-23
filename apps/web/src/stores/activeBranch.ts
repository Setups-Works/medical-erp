"use client";

import { useSyncExternalStore } from "react";
import { isPractising } from "./practice";

/**
 * The branch picked after sign-in. Browser-only preference (no API call): it narrows the dashboard lists that already
 * take a branch. It grants nothing; the server still checks every request.
 */
/** The practice company (AUT-12) has its own branch, so its choice never replaces the real one. */
const key = () => (isPractising() ? "meno.activeBranch.practice" : "meno.activeBranch");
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
  if (id) localStorage.setItem(key(), id);
  else localStorage.removeItem(key());
  listeners.forEach((l) => l());
}

export const useStoredBranch = () =>
  useSyncExternalStore(
    subscribe,
    () => localStorage.getItem(key()) ?? undefined,
    () => undefined,
  );
