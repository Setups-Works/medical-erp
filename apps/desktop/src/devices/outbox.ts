import { newDeviceKey, publicKeyOf, signBill, type SignedBill } from "./signing";
import type { LocalDb } from "../offline/db/localDb";
import type { Vault } from "./vault";

const KEY = "signing-key";
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const MAX_PAYLOAD = 100_000;

type Series = { docType: string; from: string; to: string; start: string; padding: number; nextValue: number };

const isSeries = (v: unknown): v is Series => {
  const s = v as Partial<Series> | null;
  return !!s && [s.docType, s.from, s.to, s.start].every((x) => typeof x === "string") && Number.isInteger(s.padding) && s.padding! >= 1 && s.padding! <= 9 && Number.isSafeInteger(s.nextValue) && s.nextValue! >= 1;
};

/** The business day is India's, as on the server. */
const indianDay = (now: Date) => new Date(now.getTime() + 330 * 60_000).toISOString().slice(0, 10);

/** This computer's series for a document made now, from the copy the server sent. */
export function seriesFor(head: Record<string, unknown> | null, docType: unknown, now: Date): Series | null {
  const all = (head?.extras as { series?: unknown } | undefined)?.series;
  const day = indianDay(now);
  return Array.isArray(all) ? (all.filter(isSeries).find((s) => s.docType === docType && s.from <= day && day <= s.to) ?? null) : null;
}

function docNoOf(bill: SignedBill): string | null {
  try {
    const no = (JSON.parse(bill.payload) as { offline?: { docNo?: unknown } }).offline?.docNo;
    return typeof no === "string" ? no : null;
  } catch {
    return null;
  }
}

const numberIn = (bill: SignedBill, start: string) => {
  const no = docNoOf(bill);
  return no?.startsWith(start) ? Number(no.slice(start.length)) || 0 : 0;
};

/**
 * Bills waiting to reach the server (POS-15, SEC-02): signed when made, kept encrypted, removed only once the server
 * has answered for them.
 */
export class Outbox {
  constructor(
    private readonly vault: Vault,
    private readonly db: LocalDb,
    private readonly now: () => Date = () => new Date(),
  ) {}

  /** Makes this computer's key the first time; null when there is no OS keystore. */
  publicKey(): string | null {
    let pem = this.vault.readSecret(KEY);
    if (!pem) {
      pem = newDeviceKey();
      if (!this.vault.writeSecret(KEY, pem)) return null;
    }
    return publicKeyOf(pem);
  }

  pending(): SignedBill[] {
    return this.db.bills();
  }

  /** The checked parts of a request to keep something, or null. */
  private request(input: unknown) {
    const v = input as { key?: unknown; payload?: unknown; docType?: unknown } | null;
    const device = this.vault.read();
    const pem = this.vault.readSecret(KEY);
    if (!device || !pem || !v || typeof v.key !== "string" || !UUID.test(v.key)) return null;
    if (typeof v.payload !== "string" || v.payload.length === 0 || v.payload.length > MAX_PAYLOAD) return null;
    const issuedAt = this.now().toISOString().replace(/\.\d{3}Z$/, "Z");
    return { key: v.key, payload: v.payload, docType: v.docType, sign: (payload: string) => signBill(pem, { deviceId: device.id, key: v.key as string, issuedAt, payload }) };
  }

  /**
   * As `add`, with the next number of this computer's own series (POS-15) written into the signed text. `docNo` is null when
   * the server has given this computer no series for that day: the document is kept without a number then.
   */
  issue(input: unknown): { docNo: string | null } | null {
    const r = this.request(input);
    if (!r) return null;
    let body: { offline?: Record<string, unknown> };
    try {
      body = JSON.parse(r.payload) as { offline?: Record<string, unknown> };
    } catch {
      return null;
    }
    const series = seriesFor(this.db.head(), r.docType, this.now());
    if (!series) return this.add(input) ? { docNo: null } : null;
    // Numbers on documents still waiting count too, in case the counter itself was lost with a damaged file.
    const waiting = this.db.bills().map((b) => numberIn(b, series.start)).reduce((a, b) => Math.max(a, b), 0);
    const kept = this.db.issue(r.key, series.start, Math.max(series.nextValue, waiting + 1), (next) => {
      const digits = String(next).padStart(series.padding, "0");
      return digits.length > series.padding ? null : r.sign(JSON.stringify({ ...body, offline: { ...body.offline, docNo: series.start + digits } }));
    });
    return kept ? { docNo: docNoOf(kept) } : null;
  }

  /** Returns false (nothing saved) for bad input, an unlinked computer or no keystore: the counter must not say "saved". */
  add(input: unknown): boolean {
    const r = this.request(input);
    // The same bill again is already kept.
    return r !== null && this.db.addBills([r.sign(r.payload)]) !== null;
  }

  /** Puts bills from a backup back in the queue (DSK-06), skipping ones already waiting. Returns how many were added. */
  restore(bills: readonly SignedBill[]): number {
    return this.db.addBills(bills.filter((b) => UUID.test(b.key))) ?? 0;
  }

  remove(key: unknown): boolean {
    if (typeof key !== "string") return false;
    return this.db.removeBill(key);
  }
}
