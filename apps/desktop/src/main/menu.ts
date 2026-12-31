import { app, BrowserWindow, dialog, ipcMain, Menu, shell } from "electron";
import { writeFile } from "node:fs/promises";
import { join } from "node:path";
import { checkForUpdatesNow } from "../updater";
import { readSettings, writeSetting } from "./settings";
import { buildTemplate, parseMenuData, type MenuData } from "./menuTemplate";

async function savePdf(win: BrowserWindow | null): Promise<void> {
  if (!win) return;
  try {
    const name = win.getTitle().replace(/[^\p{L}\p{N} ._-]+/gu, "").trim() || "Marunthagam";
    const { canceled, filePath } = await dialog.showSaveDialog(win, { defaultPath: join(app.getPath("documents"), `${name}.pdf`), filters: [{ name: "PDF", extensions: ["pdf"] }] });
    if (!canceled && filePath) await writeFile(filePath, await win.webContents.printToPDF({ printBackground: true, pageSize: "A4" }));
  } catch {
    if (!win.isDestroyed()) void dialog.showMessageBox(win, { type: "warning", message: "Couldn't save the PDF.", detail: "Check that the folder can be written to and that the file isn't open, then try again." });
  }
}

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
        otherWindow: (by) => {
          // By id: the order they were opened in, which going round them doesn't change.
          const all = BrowserWindow.getAllWindows().filter((w) => w.isVisible()).sort((a, b) => a.id - b.id);
          const at = all.findIndex((w) => w.isFocused());
          const next = all[(at + by + all.length) % all.length];
          if (next?.isMinimized()) next.restore();
          next?.focus();
        },
        checkForUpdates: () => checkForUpdatesNow(),
        // The system's own print window, for the page as it stands. Bills print through their own buttons (silentPrint.ts).
        print: () => contents()?.print({ silent: false, printBackground: true }),
        savePdf: () => void savePdf(BrowserWindow.getFocusedWindow() ?? opts.window()),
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
