import { app, BrowserWindow, ipcMain, powerMonitor, safeStorage, session } from "electron";
import { join } from "node:path";
import { idleLockTracker } from "./idle";
import { Outbox } from "./outbox";
import { parseDeviceRecord, Vault } from "./vault";

const POLL_MS = 15_000;

/** The device channels (window.meno.device) and the idle lock. Every input is checked before use. */
export function registerDeviceHandlers(getWindow: () => BrowserWindow | null, idleLockMinutes: number): void {
  const vault = new Vault(join(app.getPath("userData"), "vault"), safeStorage);
  const outbox = new Outbox(vault);
  ipcMain.handle("meno:device-get", () => vault.read());
  ipcMain.handle("meno:license-save", (_e, value: unknown) =>
    typeof value === "string" && value.length <= 8192 && /^[\w-]+\.[\w-]+\.[\w-]+$/.test(value) ? vault.writeSecret("license", value) : false,
  );
  ipcMain.handle("meno:license-get", () => vault.readSecret("license"));
  ipcMain.handle("meno:device-public-key", () => outbox.publicKey());
  ipcMain.handle("meno:offline-add", (_e, value: unknown) => outbox.add(value));
  ipcMain.handle("meno:offline-pending", () => outbox.pending());
  ipcMain.handle("meno:offline-remove", (_e, key: unknown) => outbox.remove(key));
  ipcMain.handle("meno:device-set", (_e, value: unknown) => {
    const record = parseDeviceRecord(value);
    return record ? vault.write(record) : false;
  });
  // Remote wipe (the server says this computer is retired): local data, caches and the sign-in cookie go.
  ipcMain.handle("meno:device-wipe", async () => {
    vault.wipe();
    await session.defaultSession.clearStorageData();
    await session.defaultSession.clearCache();
    return true;
  });
  const crossed = idleLockTracker(idleLockMinutes * 60);
  setInterval(() => {
    if (crossed(powerMonitor.getSystemIdleTime())) getWindow()?.webContents.send("meno:idle-lock");
  }, POLL_MS).unref();
  powerMonitor.on("lock-screen", () => getWindow()?.webContents.send("meno:idle-lock"));
}
