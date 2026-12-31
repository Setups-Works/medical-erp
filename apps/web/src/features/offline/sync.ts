/**
 * The desktop sync engine's one pass (DSK-02, POS-15): send waiting bills oldest first, then take a fresh copy of the
 * counter's branch, of which only the parts that changed travel (ADR-0033). Safe to call at any time: passes don't
 * overlap, sending is idempotent by the bill's key, and the copy changes whole or not at all.
 */
import { isApiError } from "@marunthagam/api-client";
import { toast } from "sonner";
import { loadHeld, sendHeld } from "@/features/pos/offline/held";
import { sendWaitingBills } from "@/features/pos/offlineQueue";
import { api } from "@/lib/api";
import { deviceBridge, type CopyChange } from "@/lib/desktopDevice";
import { sessionStore } from "@/lib/session";
import { isPractising } from "@/stores/practice";
import { mergeCopy, readCopy, type HeldPart } from "./copy";
import { offlineStore } from "./store";
import type { OfflineCopy } from "./types";

/** The parts behind the copy in the store; empty: take it whole. */
let held: HeldPart[] = [];

/** Reads what the computer kept; a copy made for another person or business is thrown away. */
export async function loadOffline(): Promise<void> {
  const bridge = deviceBridge();
  if (!bridge?.catalogue || !bridge.offline) return;
  const [raw, pending] = await Promise.all([bridge.catalogue.load(), bridge.offline.pending()]);
  const user = sessionStore.get()?.user;
  const copy = readCopy(raw);
  let catalogue = copy?.catalogue ?? null;
  if (catalogue && user && (catalogue.userId !== user.id || catalogue.tenantId !== user.tenantId)) catalogue = null;
  held = catalogue ? copy!.parts : [];
  offlineStore.set({ catalogue, refreshedAt: catalogue?.generatedAt ?? null, waiting: pending, loaded: true });
  await loadHeld();
}

async function reloadWaiting(): Promise<void> {
  const pending = (await deviceBridge()?.offline?.pending()) ?? [];
  offlineStore.set({ waiting: pending });
}

/** Whether the copy is due for another look: none yet, older than the server asks, or taken for someone else. */
export function refreshDue(c: OfflineCopy | null, now: number): boolean {
  return !c || now - Date.parse(c.generatedAt ?? "") >= (c.refreshSeconds ?? 0) * 1000;
}

async function refreshCatalogue(): Promise<void> {
  const bridge = deviceBridge();
  const device = await bridge?.device.get();
  if (!bridge?.catalogue || !device) return;
  const { apply } = bridge.catalogue;
  if (apply && (await refreshParts(apply, device.id))) return;
  // An older desktop app or an older server: the whole copy each time.
  const catalogue = await api.get("/api/v1/pos/offline-catalogue", { query: { deviceId: device.id } });
  // Kept only if the computer could store it encrypted: the status must never claim a copy that isn't there.
  if (await bridge.catalogue.save(JSON.stringify({ catalogue }))) show(catalogue, []);
}

function show(catalogue: OfflineCopy, parts: HeldPart[]): void {
  held = parts;
  offlineStore.set({ catalogue, refreshedAt: catalogue.generatedAt ?? null });
}

/** False when the server doesn't know this way yet. */
async function refreshParts(apply: (change: CopyChange) => Promise<boolean>, deviceId: string): Promise<boolean> {
  const user = sessionStore.get()?.user;
  const last = offlineStore.get().catalogue;
  const mine = last && last.userId === user?.id && last.tenantId === user?.tenantId;
  let from = mine ? held : [];
  let extras = mine ? last.extras : undefined;
  for (;;) {
    let changes;
    try {
      changes = await api.post("/api/v1/pos/offline-catalogue/changes", { body: { deviceId, parts: from.map(({ no, hash }) => ({ no, hash })), customersHash: extras?.customersHash ?? "", returnsHash: extras?.returnsHash ?? "" } });
    } catch (e) {
      if (isApiError(e) && (e.status === 404 || e.status === 405)) return false;
      throw e;
    }
    const next = mergeCopy(from, changes, extras);
    if (await apply(next.change)) {
      show(next.catalogue, next.parts);
      return true;
    }
    // What is on the disk isn't what this window thought (another window refreshed it): once more, whole.
    if (from.length === 0) return true;
    from = [];
    extras = undefined;
  }
}

let running: Promise<void> | null = null;

/** `force`: take a fresh copy even if it isn't due (Sync now, and after a bill was saved). */
export function syncNow(force = false): Promise<void> {
  running ??= (async () => {
    const bridge = deviceBridge();
    // While practising nothing is sent or copied: real bills must not go into the practice company.
    if (!bridge?.catalogue || !bridge.offline || isPractising()) return;
    offlineStore.set({ syncing: true });
    try {
      // Restored without a connection there is no access token yet; this fetches one from the sign-in cookie.
      if (!sessionStore.accessToken() && !(await api.refresh())) return;
      const { sent, heldBack } = await sendWaitingBills();
      await sendHeld();
      if (sent > 0) toast.success(`${sent} saved bill${sent === 1 ? "" : "s"} sent.`);
      if (heldBack > 0) {
        offlineStore.set({ heldBack: offlineStore.get().heldBack + heldBack });
        toast.error(`${heldBack} saved bill${heldBack === 1 ? " was" : "s were"} held back. See Devices (Ctrl+Alt+Y).`);
      }
      await reloadWaiting();
      if (force || sent + heldBack > 0 || refreshDue(offlineStore.get().catalogue, Date.now())) await refreshCatalogue();
    } catch {
      // No answer (the connection store already knows) or a refusal: what is kept stays, and the next pass tries again.
    } finally {
      offlineStore.set({ syncing: false });
    }
  })().finally(() => {
    running = null;
  });
  return running;
}

export const afterBillKept = reloadWaiting;
