"use client";

/** Bills put on hold without a connection (POS-09, POS-15): kept encrypted by the desktop app, sent when it returns. */
import type { HeldBillHoldRequest, PosItem } from "@marunthagam/api-client";
import { isApiError, isNoAnswerStatus } from "@marunthagam/api-client";
import { offlineStore } from "@/features/offline/store";
import type { LocalHeld, OfflineCopy } from "@/features/offline/types";
import { api } from "@/lib/api";
import { deviceBridge } from "@/lib/desktopDevice";
import { sessionStore } from "@/lib/session";
import { isPractising } from "@/stores/practice";
import { heldToCart, type CartLine } from "../cart";
import { itemFromCopy, type Taken } from "./engine";

export const canHoldHere = () => Boolean(deviceBridge()?.held);

export async function loadHeld(): Promise<LocalHeld[]> {
  const rows = (await deviceBridge()?.held?.list()) ?? [];
  const tenantId = sessionStore.get()?.user?.tenantId;
  const held = rows.flatMap(({ key, json }) => {
    try {
      const h = { ...(JSON.parse(json) as LocalHeld), key };
      return h.tenantId === tenantId ? [h] : [];
    } catch {
      return [];
    }
  });
  offlineStore.set({ held });
  return held;
}

/** False when this computer couldn't keep it. */
export async function holdHere(key: string, request: HeldBillHoldRequest, customer: LocalHeld["customer"]): Promise<boolean> {
  const bridge = deviceBridge()?.held;
  const tenantId = sessionStore.get()?.user?.tenantId;
  if (!bridge || !tenantId || isPractising()) return false;
  const held: LocalHeld = { key, tenantId, heldAt: new Date().toISOString(), request, customer };
  if (!(await bridge.put({ key, json: JSON.stringify(held) }))) return false;
  await loadHeld();
  return true;
}

export type Recalled = { lines: CartLine[]; missing: string[] };

/** The held medicines on the copy's stock and prices. */
export function heldCart(held: LocalHeld, c: OfflineCopy, taken: Taken, now: Date): Recalled {
  const out: Recalled = { lines: [], missing: [] };
  for (const l of held.request.lines ?? []) {
    const item: PosItem | undefined = itemFromCopy(c, taken, l.itemId, now);
    const line = heldToCart(l, item, Boolean(c.looseSale));
    if (line) out.lines.push(line);
    else out.missing.push(c.items?.find((i) => i.id === l.itemId)?.name ?? "a medicine");
  }
  return out;
}

/** Takes it off the hold; false when it has already gone to the held bills of the branch. */
export async function takeHeld(key: string): Promise<boolean> {
  const there = (await loadHeld()).some((h) => h.key === key);
  if (there) {
    await deviceBridge()?.held?.remove(key);
    await loadHeld();
  }
  return there;
}

/** Refused once (its stock is gone, say): it stays on this computer to be recalled here, and isn't sent again. */
const refused = new Set<string>();

export async function sendHeld(): Promise<void> {
  if (isPractising()) return;
  for (const { key, request } of await loadHeld()) {
    if (refused.has(key)) continue;
    try {
      await api.post("/api/v1/sales/held-bills", { body: request, idempotencyKey: key });
      await deviceBridge()?.held?.remove(key);
    } catch (e) {
      if (!isApiError(e) || isNoAnswerStatus(e.status)) break;
      refused.add(key);
    }
  }
  await loadHeld();
}
