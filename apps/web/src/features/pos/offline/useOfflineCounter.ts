"use client";

import { useMemo } from "react";
import { useOfflineState } from "@/features/offline/store";
import { deviceBridge } from "@/lib/desktopDevice";
import { useSessionUser } from "@/lib/session";
import { useReachable } from "@/stores/connection";
import { usePractising } from "@/stores/practice";
import { takenByBills, type Taken } from "./engine";
import type { OfflineCopy, WaitingBill } from "@/features/offline/types";

export type OfflineCounter = { catalogue: OfflineCopy; taken: Taken; waiting: readonly WaitingBill[] };

/**
 * `cutOff`: the desktop app can't reach the server. `offline`: the copy to bill from then, null when there is none for
 * this person. `reading`: the copy is still being read, just after the start. In a browser both stay off: there is nowhere to keep a copy.
 */
export function useOfflineCounter(): { cutOff: boolean; reading: boolean; offline: OfflineCounter | null } {
  const reachable = useReachable();
  const practising = usePractising();
  const user = useSessionUser();
  const { catalogue, waiting, loaded } = useOfflineState();
  const cutOff = !reachable && !practising && Boolean(deviceBridge()?.catalogue);
  const mine = catalogue && catalogue.userId === user?.id && catalogue.tenantId === user?.tenantId ? catalogue : null;
  const taken = useMemo(() => takenByBills(mine, waiting.map((b) => b.payload)), [mine, waiting]);
  return { cutOff, reading: cutOff && !loaded, offline: cutOff && mine ? { catalogue: mine, taken, waiting } : null };
}
