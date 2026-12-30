import { app, ipcMain, type WebContents } from "electron";
import { existsSync, readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { parseApiOrigin } from "./config";

/**
 * The web app's public address, for what leaves this computer: the QR on a printed bill, a link sent to a customer. The app's
 * own pages live at meno://app, which nobody else can open. `MENO_WEB_URL`, else `webUrl` in config.json, set under Devices.
 */
const file = () => join(app.getPath("userData"), "config.json");

const read = (): Record<string, unknown> => {
  try {
    const value: unknown = existsSync(file()) ? JSON.parse(readFileSync(file(), "utf8")) : {};
    return value && typeof value === "object" && !Array.isArray(value) ? (value as Record<string, unknown>) : {};
  } catch {
    return {};
  }
};

export const loadWebOrigin = (): string | null => parseApiOrigin(process.env.MENO_WEB_URL) ?? parseApiOrigin(read().webUrl);

export function registerWebAddress(fromApp: (sender: WebContents) => boolean, apiOrigin: string): void {
  ipcMain.on("meno:addresses", (e) => {
    e.returnValue = fromApp(e.sender) ? { web: loadWebOrigin(), api: apiOrigin } : { web: null, api: null };
  });
  ipcMain.handle("meno:web-address-set", (e, value: unknown) => {
    if (!fromApp(e.sender)) return null;
    const origin = value === "" ? null : parseApiOrigin(value);
    if (value !== "" && !origin) return null;
    const { webUrl: _old, ...rest } = read();
    writeFileSync(file(), `${JSON.stringify(origin ? { ...rest, webUrl: origin } : rest, null, 2)}\n`);
    return { web: loadWebOrigin(), api: apiOrigin };
  });
}
