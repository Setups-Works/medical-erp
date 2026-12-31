import { app, BrowserWindow, dialog, shell } from "electron";
import type { AppUpdater, UpdateDownloadedEvent } from "electron-updater";
import { bundleOf, canReplace, clearStages, hasDeveloperSignature, swapIn, unpackBeside } from "./macSwap";

/**
 * Auto-update from the GitHub Releases of Setups-Works/medical-erp (feed written by electron-builder into the app).
 * Checks at start and every 4 hours; the new version downloads in the background and installs when the user agrees
 * or at the next quit, on Windows without showing the setup again. Skipped in dev (not packaged). A Mac app without a developer's signature replaces itself
 * (macSwap.ts), because macOS's own updater refuses it.
 */
const FOUR_HOURS = 4 * 60 * 60 * 1000;
const RELEASES = "https://github.com/Setups-Works/medical-erp/releases/latest";
let manual = false;

/** Loaded when it is first needed: it is the largest library the app has, and opening the window must not wait for it. */
let loaded: Promise<AppUpdater> | null = null;
const updater = (): Promise<AppUpdater> => (loaded ??= prepare());

async function prepare(): Promise<AppUpdater> {
  const { autoUpdater } = await import("electron-updater");
  if (process.platform === "darwin" && !(await hasDeveloperSignature(bundleOf(app.getPath("exe"))))) replaceItself(autoUpdater);
  return autoUpdater;
}

/** electron-updater still finds, downloads and checks the update; only the last step, macOS's own updater, is replaced. */
function replaceItself(autoUpdater: AppUpdater): void {
  const bundle = bundleOf(app.getPath("exe"));
  let ready: string | null = null;
  clearStages(bundle);
  const own = autoUpdater as unknown as { updateDownloaded: (file: unknown, event: UpdateDownloadedEvent) => Promise<string[]>; quitAndInstall: () => void };
  own.updateDownloaded = async (_file, event) => {
    ready = await unpackBeside(event.downloadedFile, bundle);
    autoUpdater.emit("update-downloaded", event);
    return [];
  };
  own.quitAndInstall = () => {
    app.relaunch();
    app.quit();
  };
  // After the windows are gone: they read their pages from inside the app.
  app.on("will-quit", () => {
    if (ready) swapIn(ready, bundle);
    ready = null;
  });
}

async function tellByHand(version: string): Promise<void> {
  const { response } = await dialog.showMessageBox({
    type: "info",
    buttons: ["Open the download page", "Later"],
    defaultId: 0,
    message: `Marunthagam ${version} is available.`,
    detail: "It can't be installed from where Marunthagam is now. Move Marunthagam to the Applications folder, or download the new version and install it by hand.",
  });
  if (response === 0) await shell.openExternal(RELEASES);
}

export async function initUpdater(getWindow: () => BrowserWindow | null): Promise<void> {
  if (!app.isPackaged) return;
  const autoUpdater = await updater();
  const byHand = process.platform === "darwin" && !canReplace(bundleOf(app.getPath("exe")));
  autoUpdater.autoDownload = !byHand;
  autoUpdater.autoInstallOnAppQuit = true;
  let told = "";
  autoUpdater.on("update-available", (info) => {
    if (!byHand || (told === info.version && !manual)) return;
    told = info.version;
    manual = false;
    void tellByHand(info.version);
  });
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
    void (win ? dialog.showMessageBox(win, opts) : dialog.showMessageBox(opts)).then(({ response }) => {
      // Windows: no setup wizard again, in the folder chosen the first time, and the app opens afterwards.
      if (response === 0) autoUpdater.quitAndInstall(true, true);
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
