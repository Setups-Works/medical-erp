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
    const db = new LocalDb(join(root, "vault"), vault);
    const outbox = new Outbox(vault, db, () => new Date("2026-12-22T10:00:00.500Z"));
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
    db.close();
    rmSync(root, { recursive: true, force: true });
  });

  it("numbers documents from this computer's own series, once each, and carries on after a restart", () => {
    const root = mkdtempSync(join(tmpdir(), "meno-outbox-"));
    const vault = new Vault(join(root, "vault"), keystore);
    const day = "2026-12-22T10:00:00Z";
    const id = "0192f3a4-0000-7000-8000-000000000001";
    const series = { docType: "INV", from: "2026-04-01", to: "2027-03-31", start: "D1/26-27/", padding: 5, nextValue: 4 };
    const head = (extras: unknown) => ({ head: JSON.stringify({ tenantId: id, branchId: id, extras }), parts: [], hashes: {}, reset: true });
    const key = (n: number) => `0192f3a4-0000-7000-8000-00000000001${n}`;
    const issue = (o: Outbox, n: number, docType = "INV") => o.issue({ key: key(n), docType, payload: JSON.stringify({ lines: [], offline: { total: "1.00" } }) });
    let db = new LocalDb(join(root, "vault"), vault);
    let outbox = new Outbox(vault, db, () => new Date(day));
    outbox.publicKey();
    vault.write({ id, name: "Counter 1" });
    expect(issue(outbox, 1)).toEqual({ docNo: null }); // no series yet: kept, not numbered
    db.changeCopy(head({ series: [series] }));
    expect(issue(outbox, 2)).toEqual({ docNo: "D1/26-27/00004" });
    expect(issue(outbox, 2)).toEqual({ docNo: "D1/26-27/00004" });
    expect(JSON.parse(outbox.pending()[1]!.payload).offline).toEqual({ total: "1.00", docNo: "D1/26-27/00004" });
    outbox.remove(key(2));
    db.close();
    db = new LocalDb(join(root, "vault"), vault);
    outbox = new Outbox(vault, db, () => new Date(day));
    expect(issue(outbox, 3)).toEqual({ docNo: "D1/26-27/00005" });
    expect(issue(outbox, 4, "CN")).toEqual({ docNo: null });
    db.changeCopy(head({ series: [{ ...series, nextValue: 100_000 }] }));
    expect(issue(outbox, 5)).toBeNull(); // used up: refused, not a longer number
    expect(outbox.pending()).toHaveLength(3);
    db.close();
    rmSync(root, { recursive: true, force: true });
  });
});
