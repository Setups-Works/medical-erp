"use client";

import type { PosBillRequest } from "@meno/api-client";
import { isApiError } from "@meno/api-client";
import { api } from "@/lib/api";
import { deviceBridge } from "@/lib/desktopDevice";
import { VOUCHER } from "./payment";

/**
 * Desktop app only (POS-15, first slice): when saving a priced bill fails because the server can't be reached, sign it
 * and keep it on this computer. False when this is not possible; the counter then shows the normal error.
 */
export async function keepBillForLater(error: unknown, body: PosBillRequest, key: string): Promise<boolean> {
  const offline = deviceBridge()?.offline;
  // Only the server knows what is left on a gift voucher, so such a bill has to wait for the connection.
  if (body.payments?.some((p) => p.tender === VOUCHER)) return false;
  if (!offline || !body.branchId || !isApiError(error) || error.status !== 0) return false;
  return offline.add({ key, payload: JSON.stringify(body) });
}

/** Sends waiting bills, oldest first; stops at the first one the server doesn't answer. Returns what was held back. */
export async function sendWaitingBills(): Promise<{ sent: number; heldBack: number }> {
  const offline = deviceBridge()?.offline;
  const done = { sent: 0, heldBack: 0 };
  if (!offline) return done;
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
