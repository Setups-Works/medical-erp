"use client";

import { useSyncExternalStore } from "react";

/** A Marunthagam staff member looking at a business with its owner's consent (PLT-15). In memory only, like the session. */
export type SupportBanner = { business: string; staffName: string; expiresAt: string; scope: string };

let current: SupportBanner | null = null;
const listeners = new Set<() => void>();

export const supportSessionStore = {
  get: () => current,
  set(next: SupportBanner | null) {
    current = next;
    listeners.forEach((l) => l());
  },
};

export function useSupportSession(): SupportBanner | null {
  return useSyncExternalStore(
    (l) => {
      listeners.add(l);
      return () => listeners.delete(l);
    },
    () => current,
    () => null,
  );
}
