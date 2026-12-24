"use client";

import { useEffect, useState } from "react";
import { toast } from "sonner";
import { Button, Field, Input, Select } from "@marunthagam/ui";
import type { DisplayConfig, DrawerConfig, HardwareBridge, HardwareConfig } from "@/lib/desktopHardware";

const OFF: HardwareConfig = { drawer: { kind: "off" }, display: { kind: "off" } };

/**
 * Where this computer's cash drawer and pole display are plugged in (POS-13). The desktop app checks and keeps the
 * values on this computer; what it kept comes back, so a value it refused shows as off.
 */
export function CounterHardware({ bridge }: { bridge: HardwareBridge }) {
  const [config, setConfig] = useState<HardwareConfig>(OFF);
  const [printers, setPrinters] = useState<string[]>([]);
  useEffect(() => {
    void bridge.get().then(setConfig);
    const print = (window as unknown as { meno?: { print?: { printers(): Promise<string[]> } } }).meno?.print;
    void print?.printers().then(setPrinters);
  }, [bridge]);

  const drawer = (patch: Partial<DrawerConfig>) => setConfig((c) => ({ ...c, drawer: { ...c.drawer, ...patch } }));
  const display = (patch: Partial<DisplayConfig>) => setConfig((c) => ({ ...c, display: { ...c.display, ...patch } }));

  async function save() {
    const kept = await bridge.set(config);
    const refused = kept.drawer.kind !== config.drawer.kind || kept.display.kind !== config.display.kind;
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
      <h2 id="drawer-test-title" className="text-[14px] font-medium text-ink">Cash drawer and pole display</h2>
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
      <div className="flex flex-wrap gap-2">
        <Button onClick={() => void save()} data-testid="hardware-save">Save</Button>
        <Button variant="outline" onClick={() => void test(() => bridge.openDrawer())} data-testid="drawer-open">Open drawer</Button>
        <Button variant="outline" onClick={() => void test(() => bridge.display("Marunthagam", "Display test"))}>Test display</Button>
      </div>
    </section>
  );
}
