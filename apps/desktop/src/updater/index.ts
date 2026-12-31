import { app, BrowserWindow, dialog } from "electron";
import type { AppUpdater } from "electron-updater";

/**
 * Auto-update from the GitHub Releases of Setups-Works/medical-erp (feed written by electron-builder into the app).
 * Checks at start and every 4 hours; the new version downloads in the background and installs when the user agrees
 * or at the next quit. Skipped in dev (not packaged). macOS only applies updates to a SIGNED app (Developer ID):
 * until that exists the check logs an error and the user installs the new DMG by hand (ADR-0004, Jeeva).
 */
const FOUR_HOURS = 4 * 60 * 60 * 1000;
let manual = false;

/** Loaded when it is first needed: it is the largest library the app has, and opening the window must not wait for it. */
let loaded: AppUpdater | null = null;
const updater = async (): Promise<AppUpdater> => (loaded ??= (await import("electron-updater")).autoUpdater);

export async function initUpdater(getWindow: () => BrowserWindow | null): Promise<void> {
  if (!app.isPackaged) return;
  const autoUpdater = await updater();
  autoUpdater.autoDownload = true;
  autoUpdater.autoInstallOnAppQuit = true;
  autoUpdater.on("error", (e) => {
    console.error("updater:", e.message);
    if (manual) void dialog.showMessageBox({ type: "warning", message: "Couldn’t check for updates.", detail: "Check your internet connection and try again." });
    manual = false;
  });
  autoUpdater.on("update-not-available", () => {
    if (manual) void dialog.showMessageBox({ type: "info", message: "Marunthagam is up to date.", detail: `Version ${app.getVersion()}` });
    manual = false;
  });
  autoUpdater.on("update-downloaded", (info) => {
    manual = false;
    const win = getWindow();
    const opts = {
      type: "info" as const,
      buttons: ["Restart now", "Later"],
      defaultId: 0,
      message: `Marunthagam ${info.version} is ready.`,
      detail: "Restart to finish updating. Unsaved bills are never lost: finish the current bill first.",
    };
    void (win ? dialog.showMessageBox(win, opts) : dialog.showMessageBox(opts)).then((r) => {
      if (r.response === 0) autoUpdater.quitAndInstall();
    });
  });
  const check = () => void autoUpdater.checkForUpdates().catch(() => undefined);
  check();
  setInterval(check, FOUR_HOURS).unref();
}

export function checkForUpdatesNow(): void {
  if (!app.isPackaged) {
    void dialog.showMessageBox({ type: "info", message: "Updates are checked only in the installed app." });
    return;
  }
  manual = true;
  void updater().then((u) => u.checkForUpdates()).catch(() => undefined);
}
