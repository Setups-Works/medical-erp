"use client";

import type { PosBillRequest, PosQuote } from "@marunthagam/api-client";
import { isApiError, isNoAnswerStatus } from "@marunthagam/api-client";
import { api } from "@/lib/api";
import { toast } from "sonner";
import { deviceBridge } from "@/lib/desktopDevice";
import { currentOfflineLicense, OFFLINE_LICENSE_MESSAGE } from "@/lib/offlineLicense";
import { isPractising } from "@/stores/practice";
import { offlineStore } from "@/features/offline/store";
import { blockedOffline } from "./offline/engine";
import type { returnBody } from "./offline/returns";
import { VOUCHER } from "./payment";

/** Only the server knows a gift voucher's balance, and what is left of a customer's credit right now. */
const SERVER_ONLY_TENDERS = [VOUCHER, "CREDIT"];

/** Kept on this computer; `docNo` is its number from this computer's own series, null when the server will give it one. */
export type Kept = { docNo: string | null };
type KeptBlock = { priced?: boolean; total?: string; lines?: { name?: string; batchNo?: string; qty?: string; total?: string }[] };

/** The lines as sold, so goods can come back before the bill has reached the server. */
const soldLines = (quote: PosQuote | undefined) => quote?.lines?.map((l) => ({ name: l.itemName, batchNo: l.batchNo, qty: l.qty, total: l.total }));

/**
 * Signs the document and keeps it on this computer. `offline.total`: what the customer pays or gets back; the server checks
 * it comes to the same. `docType`: number it from this computer's series; null for one the server may already have numbered.
 */
async function keep(body: PosBillRequest | ReturnType<typeof returnBody>, key: string, block: KeptBlock, docType: "INV" | "CN" | null): Promise<Kept | null> {
  const offline = deviceBridge()?.offline;
  // A practice bill (AUT-12) is never kept: it would later be sent as a real one.
  if (!offline || isPractising() || !body.branchId) return null;
  // LIC-07: after the licence's grace days, or with the clock set back, no new offline bill; waiting ones still sync.
  const state = await currentOfflineLicense();
  if (state !== "OK") {
    toast.error(OFFLINE_LICENSE_MESSAGE[state]);
    return null;
  }
  const payload = JSON.stringify({ ...body, offline: block });
  const kept = docType && offline.issue ? await offline.issue({ key, payload, docType }) : (await offline.add({ key, payload })) ? { docNo: null } : null;
  if (!kept) {
    toast.error("This bill couldn't be kept on this computer. Check that the computer is linked under Devices.");
    return null;
  }
  offlineStore.set({ waiting: await offline.pending() });
  return kept;
}

/**
 * Desktop app only (POS-15): a bill the server priced, when saving it then finds the server unreachable. The medicines
 * are already in the customer's hand, so it is kept only if nothing on it needs a check only the server can make.
 */
export async function keepBillForLater(error: unknown, body: PosBillRequest, key: string, total: string | undefined, quote?: PosQuote): Promise<Kept | null> {
  if (!deviceBridge()?.offline || isPractising() || !isApiError(error) || !isNoAnswerStatus(error.status)) return null;
  if (body.payments?.some((p) => SERVER_ONLY_TENDERS.includes(p.tender))) return null;
  const catalogue = offlineStore.get().catalogue;
  const blocked = !catalogue
    ? { message: "This computer has no offline copy yet, so the medicine rules can't be checked. Save the bill when the connection returns." }
    : body.prescriptionId
      ? { message: "A prescription can't be checked offline. Save the bill when the connection returns." }
      : blockedOffline(catalogue, (body.lines ?? []).map((l) => l.itemId), new Date());
  if (blocked) {
    toast.error(blocked.message);
    return null;
  }
  // No number of its own: the server may have saved and numbered it before the answer was lost.
  return keep(body, key, { priced: false, total, lines: soldLines(quote) }, null);
}

/** A bill priced from the offline copy, which has already passed every rule the counter can check (offline/engine.ts).
 * `sentBefore`: saving it was tried online first, so the server may already have numbered it. */
export const keepOfflineBill = (body: PosBillRequest, key: string, total: string, quote?: PosQuote, sentBefore = false): Promise<Kept | null> =>
  keep(body, key, { priced: true, total, lines: soldLines(quote) }, sentBefore ? null : "INV");

/** Goods taken back and refunded in cash (offline/returns.ts). */
export const keepOfflineReturn = (body: ReturnType<typeof returnBody>, key: string, total: string): Promise<Kept | null> => keep(body, key, { total }, "CN");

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
