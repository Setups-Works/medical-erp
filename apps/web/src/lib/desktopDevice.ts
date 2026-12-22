/** The desktop app's device bridge (`window.meno`, apps/desktop preload). In a browser there is none. */
export type DeviceRecord = { id: string; name: string };
export type DeviceBridge = {
  device: { get(): Promise<DeviceRecord | null>; set(record: DeviceRecord): Promise<boolean>; wipe(): Promise<boolean> };
  onIdleLock(handler: () => void): () => void;
};

export function deviceBridge(): DeviceBridge | null {
  if (typeof window === "undefined") return null;
  const meno = (window as unknown as { meno?: Partial<DeviceBridge> }).meno;
  return meno?.device && meno.onIdleLock ? (meno as DeviceBridge) : null;
}
