import type { Vault } from "./vault";

/**
 * What the counter keeps to work offline (DSK-02), each encrypted by the OS keystore through the vault: the read-only
 * catalogue copy and who is signed in. No native database: one file replaced whole is all a read-only copy needs
 * (ADR-0029). Retiring the computer wipes the vault, and these with it.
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

type Ipc = { handle(channel: string, listener: (event: unknown, value: unknown) => unknown): void };

export function registerOfflineStore(ipc: Ipc, vault: Vault): void {
  for (const name of Object.keys(MAX_BYTES) as OfflineName[]) {
    ipc.handle(`meno:${name}-save`, (_e, value) => (isStorable(name, value) ? vault.writeSecret(name, value) : false));
    ipc.handle(`meno:${name}-load`, () => vault.readSecret(name));
    ipc.handle(`meno:${name}-clear`, () => {
      vault.removeSecret(name);
      return true;
    });
  }
}
