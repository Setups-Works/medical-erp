"use client";

import { useSyncExternalStore } from "react";

/** Whether the shortcut sheet (`Ctrl+/`) is open. Not remembered: it is a momentary help panel. */
let open = false;
const listeners = new Set<() => void>();

const set = (next: boolean) => {
  open = next;
  listeners.forEach((l) => l());
};

export const shortcutSheetStore = { open: () => set(true), close: () => set(false), toggle: () => set(!open) };

export function useShortcutSheet() {
  return useSyncExternalStore(
    (l) => {
      listeners.add(l);
      return () => listeners.delete(l);
    },
    () => open,
    () => false,
  );
}
