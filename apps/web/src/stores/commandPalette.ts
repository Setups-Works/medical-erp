"use client";

import { useSyncExternalStore } from "react";

/** Whether command search (`Ctrl+K`, NAV-02) is open. Not remembered: it is a momentary tool. */
let open = false;
const listeners = new Set<() => void>();

const set = (next: boolean) => {
  open = next;
  listeners.forEach((l) => l());
};

export const commandPaletteStore = { open: () => set(true), close: () => set(false), toggle: () => set(!open), set };

export function useCommandPalette() {
  return useSyncExternalStore(
    (l) => {
      listeners.add(l);
      return () => listeners.delete(l);
    },
    () => open,
    () => false,
  );
}
