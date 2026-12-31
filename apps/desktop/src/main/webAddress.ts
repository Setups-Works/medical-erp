import { ipcMain, type WebContents } from "electron";
import { builtIn, parseApiOrigin } from "./config";
import { readSettings, writeSetting } from "./settings";

/**
 * The web app's public address, for what leaves this computer: the QR on a printed bill, a link sent to a customer. The app's
 * own pages live at meno://app, which nobody else can open. `MENO_WEB_URL`, else `webUrl` in config.json, set under Devices, else the one the
 * release was built for.
 */
export const loadWebOrigin = (): string | null => parseApiOrigin(process.env.MENO_WEB_URL) ?? parseApiOrigin(readSettings().webUrl) ?? builtIn("menoWebUrl");

export function registerWebAddress(fromApp: (sender: WebContents) => boolean, apiOrigin: string): void {
  ipcMain.on("meno:addresses", (e) => {
    e.returnValue = fromApp(e.sender) ? { web: loadWebOrigin(), api: apiOrigin } : { web: null, api: null };
  });
  ipcMain.handle("meno:web-address-set", (e, value: unknown) => {
    if (!fromApp(e.sender)) return null;
    const origin = value === "" ? null : parseApiOrigin(value);
    if (value !== "" && !origin) return null;
    writeSetting("webUrl", origin ?? undefined);
    return { web: loadWebOrigin(), api: apiOrigin };
  });
}
