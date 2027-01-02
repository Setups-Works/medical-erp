import { useSyncExternalStore } from "react";
import type { Slot } from "./secureStore";

/**
 * A small choice this phone remembers, needed before the first screen is drawn: `app/_layout.tsx` opens it behind the splash screen.
 * A phone that can't keep it uses it until the app closes.
 */
export function remembered<T>(slot: Slot, initial: T, read: (saved: unknown) => T) {
  let value = initial;
  const listeners = new Set<() => void>();
  const show = (next: T) => {
    value = next;
    listeners.forEach((l) => l());
  };
  const subscribe = (l: () => void) => {
    listeners.add(l);
    return () => void listeners.delete(l);
  };
  return {
    get: () => value,
    open: async () => {
      try {
        show(read(JSON.parse((await slot.read()) ?? "null")));
      } catch {
        show(initial);
      }
    },
    set: (next: T) => {
      show(next);
      void slot.write(JSON.stringify(next)).catch(() => undefined);
    },
    use: () => useSyncExternalStore(subscribe, () => value),
  };
}
