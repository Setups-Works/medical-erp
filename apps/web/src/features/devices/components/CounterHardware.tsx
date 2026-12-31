"use client";

import { useEffect, useState } from "react";
import { toast } from "sonner";
import { Button, Checkbox, Field, Input, Select } from "@marunthagam/ui";
import type { DisplayConfig, DrawerConfig, HardwareBridge, HardwareConfig, LabelLanguage, LabelPrinterConfig } from "@/lib/desktopHardware";

const LANGUAGES: { value: LabelLanguage; label: string }[] = [
  { value: "escpos", label: "ESC/POS" },
  { value: "tspl", label: "TSPL (TSC and similar)" },
  { value: "zpl", label: "ZPL (Zebra and similar)" },
];

const OFF: HardwareConfig = { drawer: { kind: "off" }, display: { kind: "off" } };

/**
 * Where this computer's cash drawer and pole display are plugged in (POS-13). The desktop app checks and keeps the
 * values on this computer; what it kept comes back, so a value it refused shows as off.
 */
export function CounterHardware({ bridge }: { bridge: HardwareBridge }) {
  const [config, setConfig] = useState<HardwareConfig>(OFF);
  const [gap, setGap] = useState("2");
  const [printers, setPrinters] = useState<string[]>([]);
  useEffect(() => {
    void bridge.get().then((kept) => {
      setConfig(kept);
      setGap(String(kept.label?.gapMm ?? 2));
    });
    const print = (window as unknown as { meno?: { print?: { printers(): Promise<string[]> } } }).meno?.print;
    void print?.printers().then(setPrinters);
  }, [bridge]);

  const drawer = (patch: Partial<DrawerConfig>) => setConfig((c) => ({ ...c, drawer: { ...c.drawer, ...patch } }));
  const display = (patch: Partial<DisplayConfig>) => setConfig((c) => ({ ...c, display: { ...c.display, ...patch } }));

  const label = (patch: Partial<LabelPrinterConfig>) => setConfig((c) => ({ ...c, label: { kind: "off", ...c.label, ...patch } }));
  const canLabel = Boolean(bridge.printLabels);

  async function save() {
    const kept = await bridge.set(config);
    const refused = kept.drawer.kind !== config.drawer.kind || kept.display.kind !== config.display.kind || (canLabel && (kept.label?.kind ?? "off") !== (config.label?.kind ?? "off"));
    setConfig(kept);
    if (refused) toast.error("Check the address, port or printer: it wasn't accepted.");
    else toast.success("Saved on this computer.");
  }

  async function test(run: () => Promise<{ ok: boolean; reason?: string }>) {
    const result = await run();
    if (result.ok) toast.success("Sent.");
    else toast.error(result.reason === "not-set-up" ? "Set it up and save first." : "Couldn't reach it. Check the cable and the settings.");
  }

  return (
    <section className="flex flex-col gap-3" aria-labelledby="drawer-test-title" data-testid="counter-hardware">
      <h2 id="drawer-test-title" className="text-[14px] font-medium text-ink">{canLabel ? "Cash drawer, pole display and label printer" : "Cash drawer and pole display"}</h2>
      <Field label="Cash drawer is plugged into">
        <Select
          value={config.drawer.kind}
          onValueChange={(kind) => drawer({ kind: kind as DrawerConfig["kind"] })}
          options={[{ value: "off", label: "No drawer" }, { value: "system", label: "A printer on this computer" }, { value: "network", label: "A network printer" }]}
          aria-label="Cash drawer is plugged into"
          data-testid="drawer-kind"
        />
      </Field>
      {config.drawer.kind === "system" && (
        <Field label="Printer">
          <Select value={config.drawer.printer ?? ""} onValueChange={(printer) => drawer({ printer })} options={printers.map((p) => ({ value: p, label: p }))} aria-label="Printer" />
        </Field>
      )}
      {config.drawer.kind === "network" && (
        <Field label="Printer address" hint="The receipt printer's IP address. Port 9100 is used.">
          <Input value={config.drawer.host ?? ""} onChange={(e) => drawer({ host: e.target.value })} data-testid="drawer-host" />
        </Field>
      )}
      <Field label="Pole display is plugged into">
        <Select
          value={config.display.kind}
          onValueChange={(kind) => display({ kind: kind as DisplayConfig["kind"] })}
          options={[{ value: "off", label: "No display" }, { value: "serial", label: "A serial or USB port" }, { value: "network", label: "The network" }]}
          aria-label="Pole display is plugged into"
          data-testid="display-kind"
        />
      </Field>
      {config.display.kind === "serial" && (
        <Field label="Port" hint="For example COM3 on Windows or /dev/ttyUSB0.">
          <Input value={config.display.path ?? ""} onChange={(e) => display({ path: e.target.value })} data-testid="display-path" />
        </Field>
      )}
      {config.display.kind === "network" && (
        <Field label="Display address">
          <Input value={config.display.host ?? ""} onChange={(e) => display({ host: e.target.value })} />
        </Field>
      )}
      {canLabel && (
        <>
          <Field label="Label printer is plugged into" hint="A thermal printer. Labels are printed from Barcodes, Print labels.">
            <Select
              value={config.label?.kind ?? "off"}
              onValueChange={(kind) => label({ kind: kind as LabelPrinterConfig["kind"] })}
              options={[{ value: "off", label: "No label printer" }, { value: "system", label: "This computer" }, { value: "network", label: "The network" }]}
              aria-label="Label printer is plugged into"
              data-testid="label-kind"
            />
          </Field>
          {config.label?.kind === "system" && (
            <Field label="Label printer" hint="On Windows, share the printer under its own name first.">
              <Select value={config.label.printer ?? ""} onValueChange={(printer) => label({ printer })} options={printers.map((p) => ({ value: p, label: p }))} aria-label="Label printer" />
            </Field>
          )}
          {config.label?.kind === "network" && (
            <Field label="Label printer address" hint="Its IP address. Port 9100 is used.">
              <Input value={config.label.host ?? ""} onChange={(e) => label({ host: e.target.value })} data-testid="label-host" />
            </Field>
          )}
          {config.label && config.label.kind !== "off" && (
            <>
              {bridge.labelLanguages && (
                <Field label="Printer language" hint="In the printer's manual, often called command set or emulation.">
                  <Select value={config.label.language ?? "escpos"} onValueChange={(v) => label({ language: v as LabelLanguage })} options={LANGUAGES.filter((l) => bridge.labelLanguages?.includes(l.value))} aria-label="Printer language" data-testid="label-language" />
                </Field>
              )}
              <Field label="Print sharpness" hint="Printed on the printer or in its manual.">
                <Select value={String(config.label.dotsPerMm ?? 8)} onValueChange={(v) => label({ dotsPerMm: v === "12" ? 12 : 8 })} options={[{ value: "8", label: "203 dpi" }, { value: "12", label: "300 dpi" }]} aria-label="Print sharpness" />
              </Field>
              <Field label="Paper">
                <Select value={config.label.paper ?? "gap"} onValueChange={(v) => label({ paper: v as "gap" | "roll" })} options={[{ value: "gap", label: "Labels with a gap between them" }, { value: "roll", label: "A plain roll" }]} aria-label="Paper" />
              </Field>
              {bridge.labelLanguages && config.label.language === "tspl" && config.label.paper !== "roll" && (
                <Field label="Gap between labels (mm)" hint="Usually 2 or 3. Measure it on the roll.">
                  <Input inputMode="decimal" value={gap} onChange={(e) => setGap(e.target.value)} onBlur={() => { const mm = Number(gap); if (gap.trim() === "" || !(mm >= 0 && mm <= 25)) return setGap(String(config.label?.gapMm ?? 2)); label({ gapMm: mm }); }} data-testid="label-gap" />
                </Field>
              )}
              {config.label.paper === "roll" && (
                <label className="flex min-h-8 items-center gap-2 text-[13.5px] text-ink pointer-coarse:min-h-10">
                  <Checkbox checked={config.label.cut ?? false} onChange={(e) => label({ cut: e.target.checked })} />
                  Cut after each label
                </label>
              )}
            </>
          )}
        </>
      )}
      <div className="flex flex-wrap gap-2">
        <Button onClick={() => void save()} data-testid="hardware-save">Save</Button>
        <Button variant="outline" onClick={() => void test(() => bridge.openDrawer())} data-testid="drawer-open">Open drawer</Button>
        <Button variant="outline" onClick={() => void test(() => bridge.display("Marunthagam", "Display test"))}>Test display</Button>
      </div>
    </section>
  );
}
