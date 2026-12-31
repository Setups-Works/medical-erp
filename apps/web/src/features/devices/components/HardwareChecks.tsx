"use client";

import { useEffect, useRef, useState } from "react";
import { Badge, Button, Callout, Field, formatDate, Icon, Input } from "@marunthagam/ui";
import { hardwareBridge, type HardwareBridge } from "@/lib/desktopHardware";
import { CounterHardware } from "./CounterHardware";
import { WebAddress } from "./WebAddress";
import { SCAN_HELP, judgeScan, type CheckResult } from "../utils";

const RESULT_BADGE: Record<CheckResult, { label: string; tint: "slate" | "green" | "red" }> = {
  idle: { label: "Not tested", tint: "slate" },
  pass: { label: "Works", tint: "green" },
  fail: { label: "Needs a look", tint: "red" },
};

/** Barcode scan test: focus the box and scan; a fast burst closed by Enter counts as a scanner. Result lives for this visit only. */
export function ScanTest() {
  const times = useRef<number[]>([]);
  const [value, setValue] = useState("");
  const [result, setResult] = useState<CheckResult>("idle");
  const [help, setHelp] = useState<string | null>(null);

  function reset() {
    times.current = [];
    setValue("");
  }

  return (
    <section className="flex flex-col gap-3" aria-labelledby="scan-test-title">
      <div className="flex flex-wrap items-center gap-2">
        <Icon name="scan" className="text-ink-3" />
        <h2 id="scan-test-title" className="text-[14px] font-medium text-ink">Barcode scanner</h2>
        <span data-testid="scan-result" className="shrink-0 whitespace-nowrap"><Badge tint={RESULT_BADGE[result].tint}>{RESULT_BADGE[result].label}</Badge></span>
      </div>
      <Field label="Scan any barcode here" hint="Click the box, then scan a medicine strip or box. A scanner types the code and presses Enter by itself.">
        <Input
          value={value}
          autoComplete="off"
          data-testid="scan-input"
          onChange={(e) => {
            // Replacing the whole value in one go (paste, drop) is not a scan.
            if (e.target.value.length - value.length === 1) times.current.push(performance.now());
            else times.current = [];
            setValue(e.target.value);
          }}
          onKeyDown={(e) => {
            if (e.key !== "Enter") return;
            e.preventDefault();
            const verdict = judgeScan(value, times.current, true);
            setResult(verdict.ok ? "pass" : "fail");
            setHelp(verdict.ok ? null : SCAN_HELP[verdict.reason]);
            reset();
          }}
        />
      </Field>
      {help && <Callout tone="warning">{help}</Callout>}
    </section>
  );
}

/** Test print: opens the browser's print dialog with a small slip. Printer profiles come with the desktop app. */
export function PrintTest() {
  const [result, setResult] = useState<CheckResult>("idle");

  function print() {
    const frame = document.createElement("iframe");
    frame.setAttribute("aria-hidden", "true");
    frame.style.cssText = "position:fixed;width:0;height:0;border:0;";
    document.body.appendChild(frame);
    const doc = frame.contentDocument;
    if (!doc || !frame.contentWindow) return frame.remove();
    const lines = ["Marunthagam test print", "If you can read this, your printer works.", formatDate(new Date().toISOString())];
    const pre = doc.createElement("pre");
    pre.textContent = lines.join("\n");
    pre.style.cssText = "font:12px monospace;margin:0;white-space:pre-wrap;";
    doc.body.appendChild(pre);
    const win = frame.contentWindow;
    win.onafterprint = () => frame.remove();
    win.focus();
    win.print();
  }

  return (
    <section className="flex flex-col gap-3" aria-labelledby="print-test-title">
      <div className="flex flex-wrap items-center gap-2">
        <Icon name="printer" className="text-ink-3" />
        <h2 id="print-test-title" className="text-[14px] font-medium text-ink">Printer</h2>
        <span data-testid="print-result" className="shrink-0 whitespace-nowrap"><Badge tint={RESULT_BADGE[result].tint}>{RESULT_BADGE[result].label}</Badge></span>
      </div>
      <p className="text-[13px] text-ink-3">Prints a short slip through your browser. Pick the bill or receipt printer in the print window.</p>
      <div className="flex flex-wrap items-center gap-2">
        <Button variant="outline" onClick={print} data-testid="print-test">
          <Icon name="printer" />
          Print a test slip
        </Button>
        <Button variant="ghost" size="sm" onClick={() => setResult("pass")}>It printed</Button>
        <Button variant="ghost" size="sm" onClick={() => setResult("fail")}>It didn't print</Button>
      </div>
    </section>
  );
}

/** The cash drawer and pole display (POS-13) are driven by the desktop app; a browser can't reach them. */
export function CashDrawerNote() {
  const [bridge, setBridge] = useState<HardwareBridge | null>(null);
  useEffect(() => setBridge(hardwareBridge()), []);
  if (bridge)
    return (
      <>
        <WebAddress />
        <CounterHardware bridge={bridge} />
      </>
    );
  return (
    <section className="flex flex-col gap-2" aria-labelledby="drawer-test-title">
      <h2 id="drawer-test-title" className="text-[14px] font-medium text-ink">Cash drawer</h2>
      <div>
        <Button variant="outline" disabled aria-describedby="drawer-why">Open drawer</Button>
      </div>
      <p id="drawer-why" className="text-[13px] text-ink-3">Needs the desktop app.</p>
    </section>
  );
}
