import { app, ipcMain, type BrowserWindow, type WebContents } from "electron";
import { existsSync, readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { NO_HARDWARE, parseHardware, type HardwareConfig } from "./config";
import { displayFrame, drawerKick } from "./escpos";
import { labelBytes, parseLabelJob } from "./label";
import { sendNetwork, sendSerial, sendSystemPrinter } from "./send";

/** A long run fills the printer's memory, and it takes nothing more until some labels are out. */
const LABEL_TIMEOUT_MS = 30_000;

type Result = { ok: boolean; reason?: string };

const file = () => join(app.getPath("userData"), "hardware.json");

function load(): HardwareConfig {
  try {
    return existsSync(file()) ? parseHardware(JSON.parse(readFileSync(file(), "utf8"))) : NO_HARDWARE;
  } catch {
    return NO_HARDWARE;
  }
}

const attempt = async (work: () => Promise<void>): Promise<Result> => {
  try {
    await work();
    return { ok: true };
  } catch (error) {
    return { ok: false, reason: error instanceof Error ? error.message.slice(0, 200) : "failed" };
  }
};

/** The counter's cash drawer and pole display (POS-13), and its label printer (INV-15). Only the app's own windows may ask. */
export function registerHardwareHandlers(isAppWindow: (sender: WebContents) => boolean, getWindow: () => BrowserWindow | null): void {
  ipcMain.handle("meno:hardware-get", (e) => (isAppWindow(e.sender) ? load() : NO_HARDWARE));
  ipcMain.handle("meno:hardware-set", async (e, raw: unknown) => {
    if (!isAppWindow(e.sender)) return NO_HARDWARE;
    const config = parseHardware(raw);
    // A system printer must be one the computer lists.
    const names = ((await getWindow()?.webContents.getPrintersAsync()) ?? []).map((p) => p.name);
    if (config.drawer.kind === "system" && !names.includes(config.drawer.printer)) config.drawer = { kind: "off" };
    if (config.label.kind === "system" && !names.includes(config.label.printer)) config.label = { kind: "off" };
    writeFileSync(file(), JSON.stringify(config), { mode: 0o600 });
    return config;
  });
  ipcMain.handle("meno:drawer-open", async (e): Promise<Result> => {
    const { drawer } = load();
    if (!isAppWindow(e.sender)) return { ok: false, reason: "not-allowed" };
    if (drawer.kind === "off") return { ok: false, reason: "not-set-up" };
    const bytes = drawerKick(drawer.pin, drawer.onMs, drawer.offMs);
    return attempt(() => (drawer.kind === "network" ? sendNetwork(drawer.host, drawer.port, bytes) : sendSystemPrinter(drawer.printer, bytes)));
  });
  ipcMain.handle("meno:label-print", async (e, raw: unknown): Promise<Result> => {
    const { label } = load();
    if (!isAppWindow(e.sender)) return { ok: false, reason: "not-allowed" };
    if (label.kind === "off") return { ok: false, reason: "not-set-up" };
    const job = parseLabelJob(raw);
    if (!job) return { ok: false, reason: "bad-label" };
    const bytes = labelBytes(job, label);
    return attempt(() => (label.kind === "network" ? sendNetwork(label.host, label.port, bytes, LABEL_TIMEOUT_MS) : sendSystemPrinter(label.printer, bytes)));
  });
  ipcMain.handle("meno:display-show", async (e, raw: unknown): Promise<Result> => {
    const { display } = load();
    if (!isAppWindow(e.sender)) return { ok: false, reason: "not-allowed" };
    if (display.kind === "off") return { ok: false, reason: "not-set-up" };
    const lines = Array.isArray(raw) ? raw : [];
    const bytes = displayFrame(String(lines[0] ?? "").slice(0, 80), String(lines[1] ?? "").slice(0, 80), display.columns);
    return attempt(() => (display.kind === "serial" ? sendSerial(display.path, bytes) : sendNetwork(display.host, display.port, bytes)));
  });
}
