import { createPublicKey, verify } from "node:crypto";
import { mkdtempSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { describe, expect, it } from "vitest";
import { Outbox } from "../src/devices/outbox";
import { billMessage, type SignedBill } from "../src/devices/signing";
import { LocalDb } from "../src/offline/db/localDb";
import { Vault, type Keystore } from "../src/devices/vault";

const keystore: Keystore = { isEncryptionAvailable: () => true, encryptString: (s) => Buffer.from(Buffer.from(s).toString("base64")), decryptString: (b) => Buffer.from(b.toString(), "base64").toString() };
const ok = (publicKey: string, b: SignedBill) =>
  verify(null, billMessage(b), createPublicKey({ key: Buffer.from(publicKey, "base64"), format: "der", type: "spki" }), Buffer.from(b.signature, "base64"));

describe("offline bill signature", () => {
  it("matches the shared vector", () => {
    const v = JSON.parse(readFileSync(join(__dirname, "../../../contracts/sync/offline-bill-vector.json"), "utf8")) as SignedBill & { publicKey: string };
    expect(ok(v.publicKey, v)).toBe(true);
    expect(ok(v.publicKey, { ...v, payload: `${v.payload} ` })).toBe(false);
  });

  it("signs, keeps once, and removes; an unlinked computer saves nothing", () => {
    const root = mkdtempSync(join(tmpdir(), "meno-outbox-"));
    const vault = new Vault(join(root, "vault"), keystore);
    const outbox = new Outbox(vault, new LocalDb(join(root, "vault"), vault), () => new Date("2026-12-22T10:00:00.500Z"));
    const bill = { key: "0192f3a4-0000-7000-8000-000000000009", payload: '{"lines":[]}' };
    const publicKey = outbox.publicKey() as string;
    expect(outbox.add(bill)).toBe(false);
    vault.write({ id: "0192f3a4-0000-7000-8000-000000000001", name: "Counter 1" });
    expect(outbox.add(bill)).toBe(true);
    expect(outbox.add(bill)).toBe(true);
    const [saved, extra] = outbox.pending();
    expect(extra).toBeUndefined();
    expect(saved?.issuedAt).toBe("2026-12-22T10:00:00Z");
    expect(ok(publicKey, saved as SignedBill)).toBe(true);
    expect(outbox.add({ key: "x", payload: "y" })).toBe(false);
    outbox.remove(bill.key);
    expect(outbox.pending()).toEqual([]);
    rmSync(root, { recursive: true, force: true });
  });
});
