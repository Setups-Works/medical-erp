/**
 * The desktop sync engine's one pass (DSK-02, POS-15): send waiting bills oldest first, then take a fresh copy of the
 * counter's branch. Safe to call at any time: passes don't overlap, sending is idempotent by the bill's key, and the
 * copy is replaced whole.
 */
import type { OfflineCatalogue } from "@marunthagam/api-client";
import { toast } from "sonner";
import { sendWaitingBills } from "@/features/pos/offlineQueue";
import { api } from "@/lib/api";
import { deviceBridge } from "@/lib/desktopDevice";
import { sessionStore } from "@/lib/session";
import { isPractising } from "@/stores/practice";
import { offlineStore } from "./store";

type Stored = { catalogue: OfflineCatalogue };

/** Reads what the computer kept; a copy made for another person or business is thrown away. */
export async function loadOffline(): Promise<void> {
  const bridge = deviceBridge();
  if (!bridge?.catalogue || !bridge.offline) return;
  const [raw, pending] = await Promise.all([bridge.catalogue.load(), bridge.offline.pending()]);
  const user = sessionStore.get()?.user;
  let catalogue: OfflineCatalogue | null = null;
  try {
    catalogue = raw ? (JSON.parse(raw) as Stored).catalogue : null;
  } catch {
    catalogue = null;
  }
  if (catalogue && user && (catalogue.userId !== user.id || catalogue.tenantId !== user.tenantId)) catalogue = null;
  offlineStore.set({ catalogue, refreshedAt: catalogue?.generatedAt ?? null, waiting: pending.map((b) => b.payload), loaded: true });
}

async function reloadWaiting(): Promise<void> {
  const pending = (await deviceBridge()?.offline?.pending()) ?? [];
  offlineStore.set({ waiting: pending.map((b) => b.payload) });
}

/** Whether the copy is due for another look: none yet, older than the server asks, or taken for someone else. */
export function refreshDue(c: OfflineCatalogue | null, now: number): boolean {
  return !c || now - Date.parse(c.generatedAt ?? "") >= (c.refreshSeconds ?? 0) * 1000;
}

async function refreshCatalogue(): Promise<void> {
  const bridge = deviceBridge();
  const device = await bridge?.device.get();
  if (!bridge?.catalogue || !device) return;
  const catalogue = await api.get("/api/v1/pos/offline-catalogue", { query: { deviceId: device.id } });
  // Kept only if the computer could store it encrypted: the status must never claim a copy that isn't there.
  if (await bridge.catalogue.save(JSON.stringify({ catalogue }))) {
    offlineStore.set({ catalogue, refreshedAt: catalogue.generatedAt ?? null });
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
