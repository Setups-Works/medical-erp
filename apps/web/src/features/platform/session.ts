"use client";

import { useSyncExternalStore } from "react";
import type { PlatformSession, PlatformStaff } from "@marunthagam/api-client";

/**
 * Marunthagam staff session (ADR-0020), separate from the tenant session in lib/session.ts. In memory only and with no
 * refresh cookie: a reload or the token's expiry (1 h) means signing in again, which suits a privileged realm.
 */
let current: PlatformSession | null = null;
let leftOnPurpose = false;
const listeners = new Set<() => void>();

export const platformSession = {
  /** Staff chose to sign out: the sign-in page then doesn't send them back to where they were. */
  signOut() {
    leftOnPurpose = true;
    this.set(null);
  },
  signedOutOnPurpose: () => leftOnPurpose,
  get: () => current,
  accessToken: () => current?.accessToken ?? null,
  set(next: PlatformSession | null) {
    current = next;
    if (next) leftOnPurpose = false;
    listeners.forEach((l) => l());
  },
  subscribe(listener: () => void) {
    listeners.add(listener);
    return () => listeners.delete(listener);
  },
};

export function usePlatformStaff(): PlatformStaff | null {
  return useSyncExternalStore(
    platformSession.subscribe,
    () => platformSession.get()?.staff ?? null,
    () => null,
  );
}
