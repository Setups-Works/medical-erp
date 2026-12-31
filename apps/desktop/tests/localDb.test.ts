import { existsSync, mkdtempSync, readdirSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { afterEach, describe, expect, it } from "vitest";
import type { SignedBill } from "../src/devices/signing";
import { Vault, type Keystore } from "../src/devices/vault";
import { LocalDb } from "../src/offline/db/localDb";

// Vite doesn't know this built-in module by name yet.
const { DatabaseSync } = process.getBuiltinModule("node:sqlite");
const keystore: Keystore = { isEncryptionAvailable: () => true, encryptString: (s) => Buffer.from(Buffer.from(s).toString("base64")), decryptString: (b) => Buffer.from(b.toString(), "base64").toString() };
const open: LocalDb[] = [];
const dirs: string[] = [];
afterEach(() => {
  open.splice(0).forEach((d) => d.close());
  dirs.splice(0).forEach((d) => rmSync(d, { recursive: true, force: true }));
});

const id = "0192f3a4-0000-7000-8000-000000000001";
const bill = (n: number): SignedBill => ({ deviceId: id, key: `0192f3a4-0000-7000-8000-00000000010${n}`, issuedAt: "2026-12-30T10:00:00Z", payload: `{"n":${n}}`, signature: "s" });
const head = JSON.stringify({ tenantId: id, branchId: id, generatedAt: "now" });
const med = (name: string) => JSON.stringify([{ name }]);

function start(root = mkdtempSync(join(tmpdir(), "meno-db-"))) {
  dirs.push(root);
  const dir = join(root, "vault");
  const vault = new Vault(dir, keystore);
  const again = () => {
    const db = new LocalDb(dir, vault);
    open.push(db);
    return db;
  };
  return { dir, vault, file: join(dir, "offline.db"), again, db: again() };
}

describe("the offline database", () => {
  it("keeps bills in order across a restart, once each", () => {
    const s = start();
    expect(s.db.addBills([bill(2), bill(1)])).toBe(2);
    expect(s.db.addBills([bill(1), bill(3)])).toBe(1);
    s.db.close();
    const db = s.again();
    expect(db.bills()).toEqual([bill(2), bill(1), bill(3)]);
    db.removeBill(bill(2).key);
    expect(db.bills()).toEqual([bill(1), bill(3)]);
  });

  it("takes over the older vault files without losing a bill", () => {
    const s = start();
    s.vault.writeSecret("outbox", JSON.stringify([bill(1), bill(2)]));
    s.vault.writeSecret("catalogue", JSON.stringify({ catalogue: { ...JSON.parse(head), items: [{ name: "A" }] } }));
    expect(s.db.bills()).toEqual([bill(1), bill(2)]);
    expect(JSON.parse(s.db.copy()!).catalogue.items).toEqual([{ name: "A" }]);
    expect(s.vault.has("catalogue")).toBe(false);
  });

  it("keeps the waiting bills where an older version finds them, and takes back what that version added", () => {
    const s = start();
    const older = () => JSON.parse(s.vault.readSecret("outbox") ?? "[]") as SignedBill[];
    s.db.addBills([bill(1), bill(2)]);
    expect(older()).toEqual([bill(1), bill(2)]);
    s.db.removeBill(bill(1).key);
    expect(older()).toEqual([bill(2)]);
    s.db.close();
    s.vault.writeSecret("outbox", JSON.stringify([bill(2), bill(3)]));
    const db = s.again();
    expect(db.bills()).toEqual([bill(2), bill(3)]);
    db.removeBill(bill(2).key);
    db.removeBill(bill(3).key);
    expect(s.vault.has("outbox")).toBe(false);
  });

  it("changes only the parts sent, and nothing at all when it would not come out right", () => {
    const { db } = start();
    expect(db.changeCopy({ head, parts: [{ no: 7, hash: "a", items: med("A") }, { no: 9, hash: "b", items: med("B") }], hashes: { 7: "a", 9: "b" }, reset: true })).toBe(true);
    expect(db.changeCopy({ head, parts: [{ no: 7, hash: "a2", items: med("A2") }], hashes: { 7: "a2", 9: "b" }, reset: false })).toBe(true);
    const copy = JSON.parse(db.copy()!);
    expect(copy.catalogue.items).toEqual([{ name: "A2" }, { name: "B" }]);
    expect(copy.parts).toEqual([{ no: 7, hash: "a2", count: 1 }, { no: 9, hash: "b", count: 1 }]);

    expect(db.changeCopy({ head, parts: [{ no: 7, hash: "x", items: med("X") }], hashes: { 7: "x", 9: "other" }, reset: false })).toBe(false);
    expect(JSON.parse(db.copy()!)).toEqual(copy);
    expect(db.changeCopy({ head, parts: [{ no: 9, hash: "", items: "[]" }], hashes: { 7: "a2" }, reset: false })).toBe(true);
    expect(JSON.parse(db.copy()!).catalogue.items).toEqual([{ name: "A2" }]);
  });

  it("puts a damaged file aside, says so, and has the waiting bills again", () => {
    const s = start();
    s.db.addBills([bill(1)]);
    s.db.close();
    writeFileSync(s.file, "not a database, but a file long enough to have a header".repeat(40));
    const db = s.again();
    expect(db.bills()).toEqual([bill(1)]);
    expect(existsSync(db.setAside!)).toBe(true);
    expect(db.addBills([bill(2)])).toBe(1);
  });

  it("does not put aside a good file that is only busy", () => {
    const s = start();
    s.db.addBills([bill(1)]);
    s.db.close();
    const other = new DatabaseSync(s.file);
    other.exec("pragma locking_mode = exclusive; begin exclusive;");
    const db = s.again();
    expect(db.addBills([bill(2)])).toBeNull();
    expect(db.setAside).toBeNull();
    other.exec("rollback");
    other.close();
    expect(db.addBills([bill(2)])).toBe(1);
    expect(db.bills()).toEqual([bill(1), bill(2)]);
  });

  it("skips a row that was tampered with or swapped, and keeps the rest", () => {
    const s = start();
    s.db.addBills([bill(1), bill(2), bill(3)]);
    s.db.close();
    const raw = new DatabaseSync(s.file);
    raw.exec(`update bill set data = (select data from bill where key = '${bill(3).key}') where key = '${bill(1).key}'`);
    raw.close();
    const db = s.again();
    expect(db.bills()).toEqual([bill(2), bill(3)]);
    expect(db.setAside).toBe(s.file);
  });

  it("never replaces a key it can't read, and keeps nothing without a keystore", () => {
    const s = start();
    s.db.addBills([bill(1)]);
    s.db.close();
    const locked = new LocalDb(s.dir, new Vault(s.dir, { ...keystore, decryptString: () => { throw new Error("locked"); } }));
    expect(locked.addBills([bill(2)])).toBeNull();
    expect(s.again().bills()).toEqual([bill(1)]);
    const none = new LocalDb(join(s.dir, "none"), new Vault(join(s.dir, "none"), { ...keystore, isEncryptionAvailable: () => false }));
    expect(none.addBills([bill(1)])).toBeNull();
    expect(readdirSync(s.dir)).not.toContain("none");
  });
});
