"use client";

import { useSyncExternalStore } from "react";

/** Whether "Switch branch" in the account menu has asked for the branch picker. */
let open = false;
const listeners = new Set<() => void>();

export function setBranchPickerOpen(next: boolean) {
  open = next;
  listeners.forEach((l) => l());
}

export const useBranchPickerOpen = () =>
  useSyncExternalStore(
    (listener) => {
      listeners.add(listener);
      return () => {
        listeners.delete(listener);
      };
    },
    () => open,
    () => false,
  );
