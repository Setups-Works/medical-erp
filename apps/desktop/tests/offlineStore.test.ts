import { mkdtempSync, readdirSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { afterEach, describe, expect, it } from "vitest";
import { isStorable, parseCopyChange, registerOfflineStore } from "../src/devices/offlineStore";
import { LocalDb } from "../src/offline/db/localDb";
import { Vault, type Keystore } from "../src/devices/vault";

const keystore: Keystore = { isEncryptionAvailable: () => true, encryptString: (s) => Buffer.from([...Buffer.from(s)].map((b) => b ^ 0x5a)), decryptString: (b) => Buffer.from([...b].map((x) => x ^ 0x5a)).toString() };
const dirs: string[] = [];
const open: LocalDb[] = [];
afterEach(() => {
  open.splice(0).forEach((d) => d.close()); // Windows can't delete a file that is open
  dirs.splice(0).forEach((d) => rmSync(d, { recursive: true, force: true }));
});

const id = "0192f3a4-0000-7000-8000-000000000001";
const catalogue = JSON.stringify({ catalogue: { tenantId: id, branchId: id, items: [{ name: "Paracetamol" }] } });
const session = JSON.stringify({ user: { id, tenantId: id }, me: {}, savedAt: 1 });

function store(keys: Keystore = keystore) {
  const root = mkdtempSync(join(tmpdir(), "meno-offline-"));
  dirs.push(root);
  const at = join(root, "vault");
  const vault = new Vault(at, keys);
  const db = new LocalDb(at, vault);
  open.push(db);
  const handlers = new Map<string, (event: unknown, value?: unknown) => unknown>();
  registerOfflineStore({ handle: (channel: string, fn: (event: unknown, value?: unknown) => unknown) => void handlers.set(channel, fn) } as never, vault, db);
  return { at, vault, db, call: async (channel: string, value?: unknown) => handlers.get(channel)!(null, value) };
}

describe("the offline copy on disk", () => {
  it("says who is signed in and whose copy it holds without the medicines, and nothing when either is missing", async () => {
    const s = store();
    await s.call("meno:session-save", session);
    expect(await s.call("meno:session-kept")).toBeNull();
    await s.call("meno:catalogue-save", JSON.stringify({ catalogue: { tenantId: id, branchId: id, userId: id, maxAgeHours: 72, items: [{ name: "Paracetamol" }] } }));
    expect(await s.call("meno:session-kept")).toEqual({ session, copy: { tenantId: id, userId: id, maxAgeHours: 72 } });
    await s.call("meno:session-clear");
    expect(await s.call("meno:session-kept")).toBeNull();
  });
  it("is encrypted, comes back whole, can be cleared, and goes with a wipe", async () => {
    const s = store();
    expect(await s.call("meno:catalogue-save", catalogue)).toBe(true);
    for (const f of readdirSync(s.at)) expect(readFileSync(join(s.at, f)).toString("latin1")).not.toContain("Paracetamol");
    expect(JSON.parse((await s.call("meno:catalogue-load")) as string).catalogue).toEqual(JSON.parse(catalogue).catalogue);
    expect(await s.call("meno:session-save", session)).toBe(true);
    expect(await s.call("meno:session-clear")).toBe(true);
    expect(await s.call("meno:session-load")).toBeNull();
    s.db.close();
    s.vault.wipe();
    expect(await s.call("meno:catalogue-load")).toBeNull();
  });

  it("keeps bills on hold encrypted until they are taken off", async () => {
    const s = store();
    expect(await s.call("meno:held-put", { key: id, json: '{"customer":"Paracetamol buyer"}' })).toBe(true);
    for (const f of readdirSync(s.at)) expect(readFileSync(join(s.at, f)).toString("latin1")).not.toContain("Paracetamol");
    expect(await s.call("meno:held-list")).toEqual([{ key: id, json: '{"customer":"Paracetamol buyer"}' }]);
    expect(await s.call("meno:held-put", { key: "x", json: "{}" })).toBe(false);
    expect(await s.call("meno:held-remove", id)).toBe(true);
    expect(await s.call("meno:held-list")).toEqual([]);
  });

  it("keeps nothing without a keystore", async () => {
    expect(await store({ ...keystore, isEncryptionAvailable: () => false }).call("meno:catalogue-save", catalogue)).toBe(false);
  });

  it("takes only what it expects from the renderer", () => {
    expect(isStorable("catalogue", catalogue)).toBe(true);
    expect(isStorable("session", session)).toBe(true);
    expect(isStorable("catalogue", session)).toBe(false);
    expect(isStorable("catalogue", "not json")).toBe(false);
    expect(isStorable("catalogue", 4)).toBe(false);
    expect(isStorable("session", JSON.stringify({ ...JSON.parse(session), me: "x".repeat(300_000) }))).toBe(false);
  });

  it("takes only a well-formed change", () => {
    const head = JSON.stringify({ tenantId: id, branchId: id });
    const good = { head, parts: [{ no: 1, hash: "a", items: "[]" }], hashes: { 2: "b" }, reset: false };
    expect(parseCopyChange(good)).toEqual(good);
    for (const bad of [null, { ...good, head: "{}" }, { ...good, head: JSON.stringify({ tenantId: id, branchId: id, items: [] }) }, { ...good, parts: [{ no: -1, hash: "a", items: "[]" }] }, { ...good, parts: [{ no: 1, hash: "a", items: "{}" }] }, { ...good, parts: [{ no: 1, hash: "a", items: "[" }] }, { ...good, hashes: { x: "b" } }, { ...good, reset: 1 }]) expect(parseCopyChange(bad)).toBeNull();
  });
});
