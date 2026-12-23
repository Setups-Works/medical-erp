/** The desktop app's cash drawer and pole display (POS-13, `window.meno.hardware`). In a browser there is none. */

export type DrawerConfig = { kind: "off" | "network" | "system"; host?: string; port?: number; printer?: string; pin?: 2 | 5; onMs?: number; offMs?: number };
export type DisplayConfig = { kind: "off" | "serial" | "network"; path?: string; host?: string; port?: number; columns?: number };
export type HardwareConfig = { drawer: DrawerConfig; display: DisplayConfig };

export type HardwareBridge = {
  get(): Promise<HardwareConfig>;
  set(config: HardwareConfig): Promise<HardwareConfig>;
  openDrawer(): Promise<{ ok: boolean; reason?: string }>;
  display(first: string, second: string): Promise<{ ok: boolean; reason?: string }>;
};

export function hardwareBridge(): HardwareBridge | null {
  if (typeof window === "undefined") return null;
  return (window as unknown as { meno?: { hardware?: HardwareBridge } }).meno?.hardware ?? null;
}
