import { newDeviceKey, publicKeyOf, signBill, type SignedBill } from "./signing";
import type { Vault } from "./vault";

const KEY = "signing-key";
const OUTBOX = "outbox";
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const MAX_PAYLOAD = 100_000;

/**
 * Bills waiting to reach the server (POS-15, SEC-02): signed when made, kept encrypted, removed only once the server
 * has answered for them.
 */
export class Outbox {
  constructor(
    private readonly vault: Vault,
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
    const raw = this.vault.readSecret(OUTBOX);
    return raw ? (JSON.parse(raw) as SignedBill[]) : [];
  }

  /** Returns false (nothing saved) for bad input, an unlinked computer or no keystore: the counter must not say "saved". */
  add(input: unknown): boolean {
    const v = input as { key?: unknown; payload?: unknown } | null;
    const device = this.vault.read();
    const pem = this.vault.readSecret(KEY);
    if (!device || !pem || !v || typeof v.key !== "string" || !UUID.test(v.key)) return false;
    if (typeof v.payload !== "string" || v.payload.length === 0 || v.payload.length > MAX_PAYLOAD) return false;
    const bills = this.pending();
    if (bills.some((b) => b.key === v.key)) return true;
    const bill = signBill(pem, { deviceId: device.id, key: v.key, issuedAt: this.now().toISOString().replace(/\.\d{3}Z$/, "Z"), payload: v.payload });
    return this.vault.writeSecret(OUTBOX, JSON.stringify([...bills, bill]));
  }

  /** Puts bills from a backup back in the queue (DSK-06), skipping ones already waiting. Returns how many were added. */
  restore(bills: readonly SignedBill[]): number {
    const waiting = this.pending();
    const added = bills.filter((b) => UUID.test(b.key) && !waiting.some((w) => w.key === b.key));
    return added.length && this.vault.writeSecret(OUTBOX, JSON.stringify([...waiting, ...added])) ? added.length : 0;
  }

  remove(key: unknown): boolean {
    if (typeof key !== "string") return false;
    return this.vault.writeSecret(OUTBOX, JSON.stringify(this.pending().filter((b) => b.key !== key)));
  }
}
