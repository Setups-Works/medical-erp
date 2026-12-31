/** @jsxImportSource react */
// Printed papers stay in English (PLT-18, ADR-0025).
import { flushSync } from "react-dom";
import { createRoot } from "react-dom/client";
import { LabelSheet } from "./components/LabelSheet";
import type { LabelSymbol } from "./labelRaster";
import type { LabelData } from "./labelUtils";

let current: HTMLIFrameElement | null = null;

/**
 * Prints the labels through the browser: a hidden frame holds only the labels at their real size, with the page the size
 * of one label, so the print window offers no other content. One label per page (a label printer's roll).
 * Printing without that window is `labelRaster.ts` and the desktop app. Sheets of stickers are not built.
 */
export function printLabels(args: { label: LabelData; fields: ReadonlySet<string>; symbol: LabelSymbol; widthMm: number; heightMm: number; count: number }): boolean {
  current?.remove();
  const frame = document.createElement("iframe");
  frame.setAttribute("aria-hidden", "true");
  frame.title = "Labels to print";
  frame.style.cssText = "position:fixed;width:0;height:0;border:0;";
  document.body.appendChild(frame);
  current = frame;
  const doc = frame.contentDocument;
  const win = frame.contentWindow;
  if (!doc || !win) {
    frame.remove();
    return false;
  }
  doc.open();
  doc.write(
    [
      "<!doctype html><html><head><meta charset='utf-8'><title>Labels</title><style>",
      `@page{size:${args.widthMm}mm ${args.heightMm}mm;margin:0}`,
      "html,body{margin:0;padding:0;background:white;color:black}",
      "body{font-family:sans-serif}", // design-ok: the print frame has no app fonts; the printer's sans-serif is used
      "</style></head><body><div id='labels'></div></body></html>",
    ].join(""),
  );
  doc.close();
  const root = createRoot(doc.getElementById("labels")!);
  flushSync(() => root.render(<LabelSheet {...args} layout="print" />));
  // Some browsers (and headless Chromium in the E2E run) fire afterprint at once because print() returns without a dialog.
  // Removing the frame then races whoever inspects it, so cleanup waits; the next print also removes a leftover frame.
  win.onafterprint = () => {
    window.setTimeout(() => {
      root.unmount();
      frame.remove();
      if (current === frame) current = null;
    }, 30_000);
  };
  win.focus();
  win.print();
  return true;
}
