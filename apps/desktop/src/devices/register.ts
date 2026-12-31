import { app, BrowserWindow, dialog, ipcMain, powerMonitor, safeStorage, session } from "electron";
import { readFileSync, statSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { goodPassphrase, openBackup, sealBackup } from "./backup";
import { ServerClock } from "./clock";
import { idleLockTracker } from "./idle";
import { LocalDb } from "../offline/db/localDb";
import { registerOfflineStore } from "./offlineStore";
import { Outbox } from "./outbox";
import { parseDeviceRecord, Vault } from "./vault";

const POLL_MS = 15_000;

/** The device channels (window.meno.device) and the idle lock. Every input is checked before use. */
export function registerDeviceHandlers(getWindow: () => BrowserWindow | null, idleLockMinutes: number, onIdle: () => void): { clock: ServerClock; id: () => string | null; forgetSession: () => void } {
  const vault = new Vault(join(app.getPath("userData"), "vault"), safeStorage);
  const clock = new ServerClock(vault);
  const db = new LocalDb(join(app.getPath("userData"), "vault"), vault);
  const outbox = new Outbox(vault, db);
  ipcMain.handle("meno:device-get", () => vault.read());
  ipcMain.handle("meno:license-save", (_e, value: unknown) =>
    typeof value === "string" && value.length <= 8192 && /^[\w-]+\.[\w-]+\.[\w-]+$/.test(value) ? vault.writeSecret("license", value) : false,
  );
  ipcMain.handle("meno:license-get", () => vault.readSecret("license"));
  ipcMain.handle("meno:device-public-key", () => outbox.publicKey());
  ipcMain.handle("meno:offline-add", (_e, value: unknown) => outbox.add(value));
  ipcMain.handle("meno:offline-issue", (_e, value: unknown) => outbox.issue(value));
  ipcMain.handle("meno:offline-pending", () => {
    const bills = outbox.pending();
    if (db.setAside) {
      const detail = `Bills that were waiting to be sent may be in this file. Keep it and ask for help before you sell offline again:\n${db.setAside}`;
      db.setAside = null;
      void dialog.showMessageBox({ type: "warning", message: "Some offline data on this computer couldn’t be read.", detail });
    }
    return bills;
  });
  ipcMain.handle("meno:offline-remove", (_e, key: unknown) => outbox.remove(key));
  ipcMain.handle("meno:server-time", () => clock.read());
  registerOfflineStore(ipcMain, vault, db);
  app.on("will-quit", () => db.close());
  // DSK-06: the waiting bills to a passphrase-protected file, and back into the queue.
  ipcMain.handle("meno:backup-export", async (_e, passphrase: unknown) => {
    const bills = outbox.pending();
    if (!goodPassphrase(passphrase)) return { ok: false, reason: "passphrase" };
    const chosen = await dialog.showSaveDialog({ defaultPath: `marunthagam-offline-${new Date().toISOString().slice(0, 10)}.menobackup` });
    if (chosen.canceled || !chosen.filePath) return { ok: false, reason: "cancelled" };
    writeFileSync(chosen.filePath, sealBackup(bills, passphrase, new Date()), { mode: 0o600 });
    return { ok: true, bills: bills.length };
  });
  ipcMain.handle("meno:backup-restore", async (_e, passphrase: unknown) => {
    if (!goodPassphrase(passphrase)) return { ok: false, reason: "passphrase" };
    const chosen = await dialog.showOpenDialog({ properties: ["openFile"], filters: [{ name: "Marunthagam backup", extensions: ["menobackup"] }] });
    const file = chosen.filePaths[0];
    if (chosen.canceled || !file) return { ok: false, reason: "cancelled" };
    const bills = statSync(file).size <= 50_000_000 ? openBackup(readFileSync(file, "utf8"), passphrase) : null;
    return bills ? { ok: true, bills: outbox.restore(bills) } : { ok: false, reason: "unreadable" };
  });
  ipcMain.handle("meno:device-set", (_e, value: unknown) => {
    const record = parseDeviceRecord(value);
    return record ? vault.write(record) : false;
  });
  // Remote wipe (the server says this computer is retired): local data, caches and the sign-in cookie go.
  ipcMain.handle("meno:device-wipe", async () => {
    db.close();
    vault.wipe();
    await session.defaultSession.clearStorageData();
    await session.defaultSession.clearCache();
    return true;
  });
  const crossed = idleLockTracker(idleLockMinutes * 60);
  const idle = () => {
    getWindow()?.webContents.send("meno:idle-lock");
    onIdle();
  };
  setInterval(() => crossed(powerMonitor.getSystemIdleTime()) && idle(), POLL_MS).unref();
  powerMonitor.on("lock-screen", idle);
  return { clock, id: () => vault.read()?.id ?? null, forgetSession: () => vault.removeSecret("session") };
}
