/**
 * What this computer holds for billing offline (DSK-02): the catalogue copy and the bills waiting to be sent. A plain
 * store, not React Query: it must survive sign-out clears and never pause when the network is down.
 */
import { useSyncExternalStore } from "react";
import type { LocalHeld, OfflineCopy, WaitingBill } from "./types";

export type OfflineState = {
  catalogue: OfflineCopy | null;
  /** When the copy was taken, as the server said (ISO). */
  refreshedAt: string | null;
  /** The bills and returns that have not reached the server, oldest first. */
  waiting: readonly WaitingBill[];
  /** Bills on hold that only this computer knows. */
  held: readonly LocalHeld[];
  /** Bills the server held back since the app started; the list to check them is on the Devices page. */
  heldBack: number;
  syncing: boolean;
  /** Read from the computer at least once. */
  loaded: boolean;
};

const EMPTY: OfflineState = { catalogue: null, refreshedAt: null, waiting: [], held: [], heldBack: 0, syncing: false, loaded: false };
let state = EMPTY;
const listeners = new Set<() => void>();

export const offlineStore = {
  get: () => state,
  set(patch: Partial<OfflineState>) {
    state = { ...state, ...patch };
    listeners.forEach((l) => l());
  },
  reset: () => offlineStore.set(EMPTY),
  subscribe(listener: () => void) {
    listeners.add(listener);
    return () => listeners.delete(listener);
  },
};

export const useOfflineState = () => useSyncExternalStore(offlineStore.subscribe, offlineStore.get, () => EMPTY);
