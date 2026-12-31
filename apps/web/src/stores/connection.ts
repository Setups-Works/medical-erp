/**
 * Whether marunthagam-api is answering. The network can be up while the server is unreachable, so this follows the API's own
 * answers (lib/api.ts), not only `navigator.onLine`. The desktop counter bills from its offline copy while it is false.
 */
import { useSyncExternalStore } from "react";

let reachable = true;
const listeners = new Set<() => void>();

export const connectionStore = {
  reachable: () => reachable,
  set(next: boolean) {
    if (next === reachable) return;
    reachable = next;
    listeners.forEach((l) => l());
  },
  subscribe(listener: () => void) {
    listeners.add(listener);
    return () => listeners.delete(listener);
  },
};

if (typeof window !== "undefined") window.addEventListener("offline", () => connectionStore.set(false));

export const useReachable = () => useSyncExternalStore(connectionStore.subscribe, connectionStore.reachable, () => true);
