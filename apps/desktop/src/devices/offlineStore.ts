import type { CopyChange, LocalDb } from "../offline/db/localDb";
import type { Vault } from "./vault";

/**
 * What the page may keep to work offline (DSK-02): the read-only catalogue copy, in SQLite (ADR-0033), and who is signed
 * in, in the vault. Both are encrypted, and retiring the computer erases them.
 */
export type OfflineName = "catalogue" | "session";

/** A few tens of thousands of batches stay well under this. */
const MAX_BYTES: Record<OfflineName, number> = { catalogue: 40_000_000, session: 200_000 };
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

const isObject = (v: unknown): v is Record<string, unknown> => typeof v === "object" && v !== null && !Array.isArray(v);
const uuid = (v: unknown) => typeof v === "string" && UUID.test(v);

const SHAPES: Record<OfflineName, (v: Record<string, unknown>) => boolean> = {
  catalogue: (v) => isObject(v.catalogue) && uuid(v.catalogue.tenantId) && uuid(v.catalogue.branchId) && Array.isArray(v.catalogue.items),
  session: (v) => isObject(v.user) && uuid(v.user.id) && uuid(v.user.tenantId) && isObject(v.me) && typeof v.savedAt === "number",
};

/** Accepts only the expected JSON text from the renderer (never trust IPC input). */
export function isStorable(name: OfflineName, value: unknown): value is string {
  if (typeof value !== "string" || Buffer.byteLength(value, "utf8") > MAX_BYTES[name]) return false;
  try {
    const parsed: unknown = JSON.parse(value);
    return isObject(parsed) && SHAPES[name](parsed);
  } catch {
    return false;
  }
}

const HASH = /^[A-Za-z0-9_-]{0,64}$/;
const MAX_PARTS = 4096;
const partNo = (v: unknown): v is number => typeof v === "number" && Number.isInteger(v) && v >= 0 && v < MAX_PARTS;

/** A refresh that brings only the parts that changed: every number, size and piece of JSON is checked. */
export function parseCopyChange(raw: unknown): CopyChange | null {
  const c = isObject(raw) ? raw : {};
  if (typeof c.head !== "string" || typeof c.reset !== "boolean" || !Array.isArray(c.parts) || c.parts.length > MAX_PARTS || !isObject(c.hashes)) return null;
  let bytes = Buffer.byteLength(c.head, "utf8");
  try {
    const head: unknown = JSON.parse(c.head);
    if (!isObject(head) || "items" in head || !uuid(head.tenantId) || !uuid(head.branchId)) return null;
    for (const p of c.parts as unknown[]) {
      if (!isObject(p) || !partNo(p.no) || typeof p.hash !== "string" || !HASH.test(p.hash) || typeof p.items !== "string") return null;
      bytes += Buffer.byteLength(p.items, "utf8");
      if (bytes > MAX_BYTES.catalogue || !Array.isArray(JSON.parse(p.items))) return null;
    }
  } catch {
    return null;
  }
  const hashes = Object.entries(c.hashes);
  if (hashes.length > MAX_PARTS || hashes.some(([no, h]) => !partNo(Number(no)) || typeof h !== "string" || !HASH.test(h))) return null;
  return { head: c.head, parts: c.parts as CopyChange["parts"], hashes: c.hashes as Record<string, string>, reset: c.reset };
}

/** A bill on hold holds at most 100 lines; one counter never has many of them. */
const MAX_HELD_BYTES = 200_000;
const MAX_HELD = 200;

type Ipc = { handle(channel: string, listener: (event: unknown, value: unknown) => unknown): void };

export function registerOfflineStore(ipc: Ipc, vault: Vault, db: LocalDb): void {
  ipc.handle("meno:session-save", (_e, value) => (isStorable("session", value) ? vault.writeSecret("session", value) : false));
  ipc.handle("meno:session-load", () => vault.readSecret("session"));
  // At every start: who is signed in and whose copy this is, without reading out the medicines (several megabytes).
  ipc.handle("meno:session-kept", () => {
    const session = vault.readSecret("session");
    const head = session ? db.head() : null;
    return session && head ? { session, copy: { tenantId: head.tenantId, userId: head.userId, maxAgeHours: head.maxAgeHours } } : null;
  });
  ipc.handle("meno:session-clear", () => {
    vault.removeSecret("session");
    return true;
  });
  ipc.handle("meno:held-put", (_e, value) => {
    const v = isObject(value) ? value : {};
    if (!uuid(v.key) || typeof v.json !== "string" || Buffer.byteLength(v.json, "utf8") > MAX_HELD_BYTES) return false;
    return db.held().length < MAX_HELD && db.putHeld(v.key as string, v.json);
  });
  ipc.handle("meno:held-list", () => db.held());
  ipc.handle("meno:held-remove", (_e, key) => uuid(key) && db.removeHeld(key as string));
  ipc.handle("meno:catalogue-save", (_e, value) => (isStorable("catalogue", value) ? db.replaceCopy(value) : false));
  ipc.handle("meno:catalogue-apply", (_e, value) => {
    const change = parseCopyChange(value);
    return change ? db.changeCopy(change) : false;
  });
  ipc.handle("meno:catalogue-load", () => db.copy());
  ipc.handle("meno:catalogue-clear", () => {
    db.clearCopy();
    return true;
  });
}
