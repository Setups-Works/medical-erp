/** The desktop app's cash drawer, pole display (POS-13) and label printer (INV-15), `window.meno.hardware`. In a browser there is none. */

export type DrawerConfig = { kind: "off" | "network" | "system"; host?: string; port?: number; printer?: string; pin?: 2 | 5; onMs?: number; offMs?: number };
export type DisplayConfig = { kind: "off" | "serial" | "network"; path?: string; host?: string; port?: number; columns?: number };
export type LabelLanguage = "escpos" | "tspl" | "zpl";
export type LabelPrinterConfig = { kind: "off" | "network" | "system"; host?: string; port?: number; printer?: string; language?: LabelLanguage; gapMm?: number; dotsPerMm?: 8 | 12; paper?: "gap" | "roll"; cut?: boolean };
/** `label` is missing in a desktop app older than label printing. */
export type HardwareConfig = { drawer: DrawerConfig; display: DisplayConfig; label?: LabelPrinterConfig };

export type HardwareBridge = {
  get(): Promise<HardwareConfig>;
  set(config: HardwareConfig): Promise<HardwareConfig>;
  openDrawer(): Promise<{ ok: boolean; reason?: string }>;
  /** Missing in a desktop app that prints labels on ESC/POS printers only. */
  labelLanguages?: readonly LabelLanguage[];
  printLabels?(job: { width: number; height: number; bits: Uint8Array; count: number }): Promise<{ ok: boolean; reason?: string }>;
  display(first: string, second: string): Promise<{ ok: boolean; reason?: string }>;
};

export function hardwareBridge(): HardwareBridge | null {
  if (typeof window === "undefined") return null;
  return (window as unknown as { meno?: { hardware?: HardwareBridge } }).meno?.hardware ?? null;
}
