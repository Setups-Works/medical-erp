/** The desktop app's device bridge (`window.meno`, apps/desktop preload). In a browser there is none. */
export type DeviceRecord = { id: string; name: string };
export type SignedBill = { deviceId: string; key: string; issuedAt: string; payload: string; signature: string };
export type BackupResult = { ok: boolean; reason?: string; bills?: number };
/** A refresh of the offline copy: its settings, the parts that changed, and the hash of every part there must be then. */
export type CopyChange = { head: string; parts: { no: number; hash: string; items: string }[]; hashes: Record<string, string>; reset: boolean };
/** Whose offline copy the computer holds, and how long it may be used. */
export type KeptCopy = { tenantId?: unknown; userId?: unknown; maxAgeHours?: unknown };
export type DeviceBridge = {
  device: { get(): Promise<DeviceRecord | null>; set(record: DeviceRecord): Promise<boolean>; wipe(): Promise<boolean>; publicKey?(): Promise<string | null> };
  offline?: {
    add(bill: { key: string; payload: string }): Promise<boolean>;
    /** As add, numbered from this computer's own series; docNo is null without one. Null: nothing was kept. */
    issue?(bill: { key: string; payload: string; docType: string }): Promise<{ docNo: string | null } | null>;
    pending(): Promise<SignedBill[]>;
    remove(key: string): Promise<boolean>;
  };
  /** Bills on hold without a connection. */
  held?: { put(bill: { key: string; json: string }): Promise<boolean>; list(): Promise<{ key: string; json: string }[]>; remove(key: string): Promise<boolean> };
  /** DSK-02: the read-only copy of the counter's branch, and who is signed in, both encrypted on this computer. */
  catalogue?: { save(json: string): Promise<boolean>; apply?(change: CopyChange): Promise<boolean>; load(): Promise<string | null>; clear(): Promise<boolean> };
  session?: { save(json: string): Promise<boolean>; load(): Promise<string | null>; kept?(): Promise<{ session: string; copy: KeptCopy } | null>; clear(): Promise<boolean> };
  /** LIC-04: the last signed license certificate, kept for offline use. */
  license?: { save(certificate: string): Promise<boolean>; get(): Promise<string | null> };
  /** LIC-07: the latest server time this computer has seen. */
  serverTime?(): Promise<number | null>;
  /** DSK-06: passphrase-protected backup of the waiting bills. */
  backup?: { export(passphrase: string): Promise<BackupResult>; restore(passphrase: string): Promise<BackupResult> };
  onIdleLock(handler: () => void): () => void;
};

export function deviceBridge(): DeviceBridge | null {
  if (typeof window === "undefined") return null;
  const meno = (window as unknown as { meno?: Partial<DeviceBridge> }).meno;
  return meno?.device && meno.onIdleLock ? (meno as DeviceBridge) : null;
}
