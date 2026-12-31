import { app, BrowserWindow, ipcMain, Menu, nativeImage, net, Notification, Tray, type WebContents } from "electron";
import { join } from "node:path";
import { AlertWatch, type Call } from "./alertWatch";
import { readSettings, writeSetting } from "./settings";

/**
 * "Tell me while Marunthagam is closed": off unless switched on (My alerts). The window closes for real, so its memory is
 * given back; the app stays in the tray (Windows, Linux) or the dock (macOS) and looks once a minute. The computer left
 * alone or locked signs the person out exactly as an open window does (SEC-09), and the looking stops.
 */
export type ClosedAlerts = { beforeWindow: () => Promise<void>; lastWindowClosed: () => boolean; idle: () => void };

export function registerClosedAlerts(opts: { apiOrigin: string; deviceId: () => string | null; forgetSession: () => void; open: (route: string) => void; fromApp: (sender: WebContents) => boolean }): ClosedAlerts {
  const on = () => readSettings().closedAlerts === true;
  let tray: Tray | null = null;

  const call: Call = async (method, path, token) => {
    const device = opts.deviceId();
    const headers = { accept: "application/json", ...(token ? { authorization: `Bearer ${token}` } : {}), ...(device ? { "X-Meno-Device": device } : {}) };
    const res = await net.fetch(`${opts.apiOrigin}${path}`, { method, headers, credentials: "include", bypassCustomProtocolHandlers: true } as RequestInit);
    return { status: res.status, body: await res.json().catch(() => null) };
  };
  const notice = (body: string, route: string) => {
    const n = new Notification({ title: "Marunthagam", body });
    n.on("click", () => opts.open(route));
    n.show();
  };
  const watch = new AlertWatch(call, (text) => notice(text, "/notifications/"), () => {
    // Nobody is signed in: there is nothing to watch, so the app isn't kept running for it.
    if (process.platform !== "darwin" && BrowserWindow.getAllWindows().length === 0) app.quit();
  });

  const showTray = () => {
    if (process.platform === "darwin" || tray) return;
    tray = new Tray(nativeImage.createFromPath(join(__dirname, "..", "..", "resources", "icons", "icon.png")).resize({ width: 16, height: 16 }));
    tray.setToolTip("Marunthagam: watching for alerts");
    tray.setContextMenu(Menu.buildFromTemplate([{ label: "Open Marunthagam", click: () => opts.open("/") }, { type: "separator" }, { label: "Quit", click: () => app.quit() }]));
    tray.on("click", () => opts.open("/"));
  };

  ipcMain.handle("meno:closed-alerts-get", (e) => opts.fromApp(e.sender) && on());
  ipcMain.handle("meno:closed-alerts-set", (e, value: unknown) => {
    if (!opts.fromApp(e.sender)) return false;
    writeSetting("closedAlerts", value === true || undefined);
    return on();
  });

  return {
    beforeWindow: async () => {
      tray?.destroy();
      tray = null;
      await watch.stop();
    },
    lastWindowClosed: () => {
      if (!on()) return false;
      showTray();
      watch.start();
      return true;
    },
    idle: () => {
      if (!watch.running || BrowserWindow.getAllWindows().length > 0) return;
      opts.forgetSession(); // or a restart without a connection would open it again
      void watch
        .stop()
        .then(() => call("POST", "/api/v1/auth/logout", null))
        .catch(() => undefined)
        .then(() => notice("Signed out because this computer was left alone. Sign in to get alerts again.", "/login/"));
    },
  };
}
