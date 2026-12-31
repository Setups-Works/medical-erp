/**
 * Where this computer's drawer, pole display and label printer are plugged in. It is about the machine, not the business, so it stays
 * on the machine (user-data `hardware.json`). The page that writes it is not trusted: every field is checked here.
 */

import { LABEL_LANGUAGES, type LabelPaper } from "./label";

export type DrawerConfig =
  | { kind: "off" }
  | { kind: "network"; host: string; port: number; pin: 2 | 5; onMs: number; offMs: number }
  | { kind: "system"; printer: string; pin: 2 | 5; onMs: number; offMs: number };
export type DisplayConfig = { kind: "off" } | { kind: "serial"; path: string; columns: number } | { kind: "network"; host: string; port: number; columns: number };
/** A label printer: the language it speaks, 8 dots per mm (203 dpi) or 12 (300 dpi), and die-cut labels (with the gap between them) or a plain roll. */
type LabelSetup = LabelPaper;
export type LabelPrinterConfig = { kind: "off" } | ({ kind: "network"; host: string; port: number } & LabelSetup) | ({ kind: "system"; printer: string } & LabelSetup);
export type HardwareConfig = { drawer: DrawerConfig; display: DisplayConfig; label: LabelPrinterConfig };

export const NO_HARDWARE: HardwareConfig = { drawer: { kind: "off" }, display: { kind: "off" }, label: { kind: "off" } };

/** Epson's usual pulse: pin 2, 50 ms on, 500 ms off. */
const PULSE = { pin: 2 as const, onMs: 50, offMs: 500 };

const object = (v: unknown): Record<string, unknown> => (v && typeof v === "object" ? (v as Record<string, unknown>) : {});
const whole = (v: unknown, min: number, max: number, fallback: number) => (typeof v === "number" && Number.isInteger(v) && v >= min && v <= max ? v : fallback);
const host = (v: unknown) => (typeof v === "string" && /^[A-Za-z0-9.\-]{1,100}$/.test(v) ? v : null);
/** A serial port, never an ordinary file: COM3, \\.\COM12, /dev/ttyUSB0, /dev/cu.usbserial-1. */
export const isSerialPath = (v: unknown): v is string => typeof v === "string" && /^(COM\d{1,3}|\\\\\.\\COM\d{1,3}|\/dev\/(tty|cu)[A-Za-z0-9._\-]{1,60})$/.test(v);
const printerName = (v: unknown) => (typeof v === "string" && v.length > 0 && v.length <= 200 && !/[\x00-\x1f]/.test(v) && !v.startsWith("-") ? v : null);

function drawer(raw: unknown): DrawerConfig {
  const d = object(raw);
  const pulse = { pin: d.pin === 5 ? (5 as const) : PULSE.pin, onMs: whole(d.onMs, 2, 500, PULSE.onMs), offMs: whole(d.offMs, 2, 500, PULSE.offMs) };
  if (d.kind === "network" && host(d.host)) return { kind: "network", host: host(d.host)!, port: whole(d.port, 1, 65535, 9100), ...pulse };
  if (d.kind === "system" && printerName(d.printer)) return { kind: "system", printer: printerName(d.printer)!, ...pulse };
  return { kind: "off" };
}

function display(raw: unknown): DisplayConfig {
  const d = object(raw);
  const columns = whole(d.columns, 8, 40, 20);
  if (d.kind === "serial" && isSerialPath(d.path)) return { kind: "serial", path: d.path, columns };
  if (d.kind === "network" && host(d.host)) return { kind: "network", host: host(d.host)!, port: whole(d.port, 1, 65535, 9100), columns };
  return { kind: "off" };
}

function label(raw: unknown): LabelPrinterConfig {
  const d = object(raw);
  const gap = typeof d.gapMm === "number" && d.gapMm >= 0 && d.gapMm <= 25 ? Math.round(d.gapMm * 10) / 10 : 2;
  const setup: LabelSetup = { language: LABEL_LANGUAGES.find((l) => l === d.language) ?? "escpos", gapMm: gap, dotsPerMm: d.dotsPerMm === 12 ? 12 : 8, paper: d.paper === "roll" ? "roll" : "gap", cut: d.cut === true };
  if (d.kind === "network" && host(d.host)) return { kind: "network", host: host(d.host)!, port: whole(d.port, 1, 65535, 9100), ...setup };
  if (d.kind === "system" && printerName(d.printer)) return { kind: "system", printer: printerName(d.printer)!, ...setup };
  return { kind: "off" };
}

export function parseHardware(raw: unknown): HardwareConfig {
  const c = object(raw);
  return { drawer: drawer(c.drawer), display: display(c.display), label: label(c.label) };
}
