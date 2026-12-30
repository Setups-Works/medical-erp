import qrcode from "qrcode-generator";
import { barcodeSymbol } from "@marunthagam/ui";
import type { LabelData } from "./labelUtils";

/** How the code is drawn on a label. A QR holds the same code, so a scan finds the same medicine. */
export type LabelSymbol = "BARCODE" | "QR";

/** One label in the printer's dots: 1 bit each, 1 is black, rows padded to a whole byte. */
export type LabelRaster = { width: number; height: number; bits: Uint8Array };

/** Empty modules a scanner needs beside a barcode and around a QR. */
const BARCODE_QUIET = 10;
const QR_QUIET = 4;
/** One dot per bar can't be read reliably from a thermal head. */
const MIN_MODULE_DOTS = 2;

export function qrModules(code: string): boolean[][] {
  const qr = qrcode(0, "M");
  qr.addData(code);
  qr.make();
  const n = qr.getModuleCount();
  return Array.from({ length: n }, (_, y) => Array.from({ length: n }, (_, x) => qr.isDark(y, x)));
}

/** Whole dots per module, so every bar is equally wide; null when the code doesn't fit in this many dots. */
export function moduleDots(modules: number, quiet: number, dots: number): number | null {
  const each = Math.floor(dots / (modules + 2 * quiet));
  return each >= MIN_MODULE_DOTS ? each : null;
}

/** RGBA pixels (black on white) to 1 bit per dot. */
export function packBits(rgba: Uint8ClampedArray, width: number, height: number): Uint8Array {
  const row = Math.ceil(width / 8);
  const bits = new Uint8Array(row * height);
  for (let y = 0; y < height; y += 1) {
    for (let x = 0; x < width; x += 1) {
      const at = (y * width + x) * 4;
      const dark = rgba[at]! + rgba[at + 1]! + rgba[at + 2]! < 384;
      if (dark) bits[y * row + (x >> 3)]! |= 0x80 >> (x & 7);
    }
  }
  return bits;
}

export const LABEL_TOO_SMALL = "This code is too long for this label size on this printer. Choose a bigger label or a QR code.";

type Args = { label: LabelData; fields: ReadonlySet<string>; symbol: LabelSymbol; widthMm: number; heightMm: number; dotsPerMm: number };

/** Draws the label as the preview lays it out, in the printer's own dots. Null when the code can't be drawn wide enough to scan. */
export function rasterLabel({ label, fields, symbol, widthMm, heightMm, dotsPerMm }: Args): LabelRaster | null {
  const width = Math.round(widthMm * dotsPerMm);
  const height = Math.round(heightMm * dotsPerMm);
  const canvas = document.createElement("canvas");
  canvas.width = width;
  canvas.height = height;
  const ctx = canvas.getContext("2d", { willReadFrequently: true });
  if (!ctx) return null;
  ctx.fillStyle = "white";
  ctx.fillRect(0, 0, width, height);
  ctx.fillStyle = "black";
  ctx.textBaseline = "top";

  const pad = Math.round(0.8 * dotsPerMm);
  const small = Math.round((5.5 * 25.4 * dotsPerMm) / 72);
  const big = Math.round((6.5 * 25.4 * dotsPerMm) / 72);
  const step = (size: number) => Math.round(size * 1.2);
  const font = (size: number, bold: boolean) => (ctx.font = `${bold ? "700 " : ""}${size}px sans-serif`); // design-ok: drawn in printer dots, the app's fonts don't apply
  const fit = (text: string, max: number) => {
    if (ctx.measureText(text).width <= max) return text;
    let cut = text;
    while (cut && ctx.measureText(`${cut}…`).width > max) cut = cut.slice(0, -1);
    return cut ? `${cut.trimEnd()}…` : "";
  };

  let left = pad;
  if (symbol === "QR") {
    const modules = qrModules(label.code);
    const side = Math.min(height, Math.round(width / 2));
    const each = moduleDots(modules.length, QR_QUIET, side);
    if (!each) return null;
    const size = each * (modules.length + 2 * QR_QUIET);
    const top = Math.floor((height - size) / 2) + each * QR_QUIET;
    modules.forEach((r, y) => r.forEach((dark, x) => dark && ctx.fillRect((x + QR_QUIET) * each, top + y * each, each, each)));
    left = size;
  }
  const room = width - left - pad;

  let y = pad;
  if (fields.has("NAME") && label.name) {
    font(big, true);
    const lines: string[] = [];
    for (const word of label.name.split(/\s+/)) {
      const last = lines.at(-1);
      if (last !== undefined && (lines.length === 2 || ctx.measureText(`${last} ${word}`).width <= room)) lines[lines.length - 1] = `${last} ${word}`;
      else lines.push(word);
    }
    for (const text of lines) {
      ctx.fillText(fit(text, room), left, y);
      y += step(big);
    }
  }
  const pairs: [string, string, boolean][] = [
    [fields.has("PACK") ? label.pack : "", fields.has("MRP") && label.mrp ? `MRP ${label.mrp}` : "", true],
    [fields.has("BATCH") && label.batchNo ? `Batch ${label.batchNo}` : "", fields.has("EXPIRY") && label.expiry ? `Exp ${label.expiry}` : "", false],
  ];
  for (const [a, b, bold] of pairs) {
    if (!a && !b) continue;
    font(small, bold);
    const end = b ? ctx.measureText(b).width : 0;
    // Beside a QR there is rarely room for both: the second goes under the first.
    font(small, false);
    const stacked = Boolean(a && b) && ctx.measureText(a).width + end + small > room && symbol === "QR";
    if (a) ctx.fillText(fit(a, stacked || !b ? room : room - end - small), left, y);
    if (stacked) y += step(small);
    if (b) {
      font(small, bold);
      ctx.fillText(fit(b, room), stacked || symbol === "QR" ? (stacked || !a ? left : width - pad - end) : width - pad - end, y);
    }
    y += step(small);
  }
  const textLine = fields.has("BARCODE_TEXT");
  const textTop = height - pad - small;
  if (textLine) {
    font(small, false);
    const text = fit(label.code, room);
    ctx.fillText(text, left + Math.max(0, Math.floor((room - ctx.measureText(text).width) / 2)), symbol === "QR" ? Math.max(y, textTop) : textTop);
  }
  if (symbol === "BARCODE") {
    const drawn = barcodeSymbol(label.code);
    const each = drawn && moduleDots(drawn.modules.length, BARCODE_QUIET, width);
    if (!drawn || !each) return null;
    const start = Math.floor((width - each * drawn.modules.length) / 2);
    const bottom = textLine ? textTop - Math.round(0.4 * dotsPerMm) : height - pad;
    const tall = Math.max(bottom - y, 0);
    if (tall < 4 * dotsPerMm) return null;
    [...drawn.modules].forEach((m, x) => m === "1" && ctx.fillRect(start + x * each, y, each, tall));
  }
  return { width, height, bits: packBits(ctx.getImageData(0, 0, width, height).data, width, height) };
}
