"use client";

import type { PosBillRequest } from "@meno/api-client";
import { isApiError } from "@meno/api-client";
import { api } from "@/lib/api";
import { toast } from "sonner";
import { deviceBridge } from "@/lib/desktopDevice";
import { currentOfflineLicense, OFFLINE_LICENSE_MESSAGE } from "@/lib/offlineLicense";
import { isPractising } from "@/stores/practice";
import { VOUCHER } from "./payment";

/**
 * Desktop app only (POS-15, first slice): when saving a priced bill fails because the server can't be reached, sign it
 * and keep it on this computer. False when this is not possible; the counter then shows the normal error.
 */
export async function keepBillForLater(error: unknown, body: PosBillRequest, key: string): Promise<boolean> {
  const offline = deviceBridge()?.offline;
  // Only the server knows what is left on a gift voucher, so such a bill has to wait for the connection.
  if (body.payments?.some((p) => p.tender === VOUCHER)) return false;
  // A practice bill (AUT-12) is never kept: it would later be sent as a real one.
  if (isPractising()) return false;
  if (!offline || !body.branchId || !isApiError(error) || error.status !== 0) return false;
  // LIC-07: after the licence's grace days, or with the clock set back, no new offline bill; waiting ones still sync.
  const state = await currentOfflineLicense();
  if (state !== "OK") {
    toast.error(OFFLINE_LICENSE_MESSAGE[state]);
    return false;
  }
  return offline.add({ key, payload: JSON.stringify(body) });
}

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
