"use client";

import type { PosBillRequest } from "@marunthagam/api-client";
import { isApiError, isNoAnswerStatus } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { toast } from "sonner";
import { deviceBridge } from "@/lib/desktopDevice";
import { currentOfflineLicense, OFFLINE_LICENSE_MESSAGE } from "@/lib/offlineLicense";
import { isPractising } from "@/stores/practice";
import { offlineStore } from "@/features/offline/store";
import { blockedOffline } from "./offline/engine";
import { VOUCHER } from "./payment";

/** Only the server knows a gift voucher's balance and a customer's credit left. */
const SERVER_ONLY_TENDERS = [VOUCHER, "CREDIT"];

/** Signs the bill and keeps it on this computer. `total`: what the customer pays; the server checks it comes to the same. */
async function keep(body: PosBillRequest, key: string, total: string | undefined, priced: boolean): Promise<boolean> {
  const offline = deviceBridge()?.offline;
  // A practice bill (AUT-12) is never kept: it would later be sent as a real one.
  if (!offline || isPractising() || !body.branchId) return false;
  // LIC-07: after the licence's grace days, or with the clock set back, no new offline bill; waiting ones still sync.
  const state = await currentOfflineLicense();
  if (state !== "OK") {
    toast.error(OFFLINE_LICENSE_MESSAGE[state]);
    return false;
  }
  if (!(await offline.add({ key, payload: JSON.stringify({ ...body, offline: { priced, total } }) }))) {
    toast.error("This bill couldn't be kept on this computer. Check that the computer is linked under Devices.");
    return false;
  }
  offlineStore.set({ waiting: (await offline.pending()).map((b) => b.payload) });
  return true;
}

/**
 * Desktop app only (POS-15): a bill the server priced, when saving it then finds the server unreachable. The medicines
 * are already in the customer's hand, so it is kept only if nothing on it needs a check only the server can make.
 */
export async function keepBillForLater(error: unknown, body: PosBillRequest, key: string, total: string | undefined): Promise<boolean> {
  if (!deviceBridge()?.offline || isPractising() || !isApiError(error) || !isNoAnswerStatus(error.status)) return false;
  if (body.payments?.some((p) => SERVER_ONLY_TENDERS.includes(p.tender))) return false;
  const catalogue = offlineStore.get().catalogue;
  const blocked = !catalogue
    ? { message: "This computer has no offline copy yet, so the medicine rules can't be checked. Save the bill when the connection returns." }
    : body.prescriptionId
      ? { message: "A prescription can't be checked offline. Save the bill when the connection returns." }
      : blockedOffline(catalogue, (body.lines ?? []).map((l) => l.itemId), new Date());
  if (blocked) {
    toast.error(blocked.message);
    return false;
  }
  return keep(body, key, total, false);
}

/** A bill priced from the offline copy, which has already passed every rule the counter can check (offline/engine.ts). */
export const keepOfflineBill = (body: PosBillRequest, key: string, total: string): Promise<boolean> => keep(body, key, total, true);

/** Sends waiting bills, oldest first; stops at the first one the server doesn't answer. Returns what was held back. */
export async function sendWaitingBills(): Promise<{ sent: number; heldBack: number }> {
  const offline = deviceBridge()?.offline;
  const done = { sent: 0, heldBack: 0 };
  // While practising, real bills wait: they must not be sent into the practice company.
  if (!offline || isPractising()) return done;
  for (const bill of await offline.pending()) {
    try {
      const result = await api.post("/api/v1/pos/offline-bills", { body: bill });
      await offline.remove(bill.key);
      if (result.status === "QUARANTINED") done.heldBack++;
      else done.sent++;
    } catch {
      break;
    }
  }
  return done;
}
