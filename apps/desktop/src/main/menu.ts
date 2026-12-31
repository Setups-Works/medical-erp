import { app, BrowserWindow, dialog, ipcMain, Menu, shell } from "electron";
import { checkForUpdatesNow } from "../updater";
import { readSettings, writeSetting } from "./settings";
import { buildTemplate, parseMenuData, type MenuData } from "./menuTemplate";

/** Draws the native menu bar and redraws it whenever the web app says who is signed in and what they may open (NAV-03). */
export function installMenu(opts: { window: () => BrowserWindow | null; newWindow: () => void; isDev: boolean }): void {
  const contents = () => (BrowserWindow.getFocusedWindow() ?? opts.window())?.webContents;
  const draw = (data: MenuData | null) => {
    const template = buildTemplate(
      data,
      {
        go: (route) => contents()?.send("meno:navigate", route),
        command: (command) => contents()?.send("meno:command", command),
        back: () => contents()?.navigationHistory.goBack(),
        forward: () => contents()?.navigationHistory.goForward(),
        newWindow: opts.newWindow,
        checkForUpdates: () => checkForUpdatesNow(),
        showLogs: () => void shell.openPath(app.getPath("logs")),
        lightGraphics: (on) => {
          writeSetting("lightGraphics", on || undefined);
          void dialog.showMessageBox({ type: "info", message: on ? "Light graphics will be on from the next start." : "Light graphics will be off from the next start.", detail: "Close Marunthagam and open it again when you're between bills." });
        },
      },
      { mac: process.platform === "darwin", isDev: opts.isDev, lightGraphics: readSettings().lightGraphics === true },
    );
    Menu.setApplicationMenu(Menu.buildFromTemplate(template));
  };
  // Only the app's own pages may change the menu.
  ipcMain.on("meno:menu-set", (event, raw: unknown) => {
    if (BrowserWindow.fromWebContents(event.sender)) draw(raw === null ? null : parseMenuData(raw));
  });
  draw(null);
}
