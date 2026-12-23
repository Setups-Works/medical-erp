/** The desktop app's device bridge (`window.meno`, apps/desktop preload). In a browser there is none. */
export type DeviceRecord = { id: string; name: string };
export type SignedBill = { deviceId: string; key: string; issuedAt: string; payload: string; signature: string };
export type DeviceBridge = {
  device: { get(): Promise<DeviceRecord | null>; set(record: DeviceRecord): Promise<boolean>; wipe(): Promise<boolean>; publicKey?(): Promise<string | null> };
  offline?: { add(bill: { key: string; payload: string }): Promise<boolean>; pending(): Promise<SignedBill[]>; remove(key: string): Promise<boolean> };
  /** LIC-04: the last signed license certificate, kept for offline use. */
  license?: { save(certificate: string): Promise<boolean>; get(): Promise<string | null> };
  onIdleLock(handler: () => void): () => void;
};

export function deviceBridge(): DeviceBridge | null {
  if (typeof window === "undefined") return null;
  const meno = (window as unknown as { meno?: Partial<DeviceBridge> }).meno;
  return meno?.device && meno.onIdleLock ? (meno as DeviceBridge) : null;
}
