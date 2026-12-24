import { app, BrowserWindow, net, protocol, session, shell } from "electron";
import { join } from "node:path";
import { loadApiOrigin, loadIdleLockMinutes } from "./config";
import { registerDeviceHandlers } from "../devices/register";
import { initUpdater } from "../updater";
import { registerHardwareHandlers } from "../devices/hardware/register";
import { registerPrintHandlers } from "../devices/printer/silentPrint";
import { installMenu } from "./menu";
import { resolveStaticFile } from "./staticPath";

/**
 * The window loads the apps/web static export through a private `meno://app` origin (not file://), so absolute
 * `/_next/...` assets, deep links and refresh behave exactly as under Nginx. `/api/*` is forwarded to marunthagam-api, which
 * keeps the browser code unchanged ("" = same origin) and the refresh cookie first-party. Nothing remote is loaded.
 */
// userData (config.json, cookies) lives in a folder named Marunthagam, not after the npm package.
app.setName("MENO");

const SCHEME = "meno";
const ORIGIN = `${SCHEME}://app`;
const devUrl = app.isPackaged ? undefined : process.env.MENO_DESKTOP_DEV_URL;
// Packaged: web build copied to resources/web by the packaging step (Jeeva). Dev: the monorepo build output.
const webRoot = app.isPackaged ? join(process.resourcesPath, "web") : join(__dirname, "..", "..", "..", "web", "out");

protocol.registerSchemesAsPrivileged([{ scheme: SCHEME, privileges: { standard: true, secure: true, supportFetchAPI: true } }]);

if (!app.requestSingleInstanceLock()) app.quit();

let mainWindow: BrowserWindow | null = null;

const CSP = [
  "default-src 'self'",
  "script-src 'self' 'unsafe-inline'", // Next inlines its hydration bootstrap
  "style-src 'self' 'unsafe-inline'",
  "img-src 'self' data: blob:",
  "font-src 'self' data:",
  "connect-src 'self'",
  "object-src 'none'",
  "base-uri 'self'",
  "frame-ancestors 'none'",
].join("; ");

function registerAppProtocol(apiOrigin: string, serverTime: (header: string | null) => void): void {
  protocol.handle(SCHEME, async (request) => {
    const url = new URL(request.url);
    if (url.hostname !== "app") return new Response("Not found", { status: 404 });
    if (url.pathname.startsWith("/api/")) {
      // Same-origin API proxy. `credentials: include` uses Electron's cookie jar, so meno_refresh survives restarts.
      const headers = new Headers(request.headers);
      headers.delete("origin");
      headers.delete("referer");
      try {
        const res = await net.fetch(`${apiOrigin}${url.pathname}${url.search}`, {
          method: request.method,
          headers,
          body: request.body,
          duplex: "half",
          credentials: "include",
          bypassCustomProtocolHandlers: true,
        } as RequestInit);
        serverTime(res.headers.get("date"));
        // net.fetch already decoded the body: drop the encoding / length headers or the renderer fails to read it.
        const out = new Headers(res.headers);
        out.delete("content-encoding");
        out.delete("content-length");
        return new Response(res.body, { status: res.status, statusText: res.statusText, headers: out });
      } catch {
        return new Response(JSON.stringify({ status: 502, title: "API unreachable" }), { status: 502, headers: { "content-type": "application/problem+json" } });
      }
    }
    const hit = resolveStaticFile(webRoot, url.pathname);
    if (!hit) return new Response("Not found", { status: 404 });
    const res = await net.fetch(`file://${hit.file}`, { bypassCustomProtocolHandlers: true });
    const headers = new Headers(res.headers);
    headers.set("Content-Security-Policy", CSP);
    headers.set("X-Content-Type-Options", "nosniff");
    return new Response(res.body, { status: hit.status, headers });
  });
}

const isAppUrl = (u: string) => u.startsWith(`${ORIGIN}/`) || (devUrl !== undefined && u.startsWith(devUrl));

function createWindow(): void {
  const win = new BrowserWindow({
    width: 1440,
    height: 900,
    minWidth: 1024,
    minHeight: 640,
    show: false,
    title: "Marunthagam",
    webPreferences: {
      preload: join(__dirname, "..", "preload", "index.js"),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
      webSecurity: true,
    },
  });
  mainWindow = win;
  win.once("ready-to-show", () => win.show());
  win.on("focus", () => (mainWindow = win));
  win.on("closed", () => {
    if (mainWindow === win) mainWindow = BrowserWindow.getAllWindows().find((w) => w !== win) ?? null;
  });
  // Never let the window leave the app: external links open in the system browser (http/https only).
  win.webContents.setWindowOpenHandler(({ url }) => {
    if (/^https?:\/\//.test(url) && !isAppUrl(url)) void shell.openExternal(url);
    return { action: "deny" };
  });
  win.webContents.on("will-navigate", (e, url) => {
    if (!isAppUrl(url)) {
      e.preventDefault();
      if (/^https?:\/\//.test(url)) void shell.openExternal(url);
    }
  });
  void win.loadURL(devUrl ?? `${ORIGIN}/`);
}

app.whenReady().then(() => {
  session.defaultSession.setPermissionRequestHandler((_wc, _perm, cb) => cb(false));
  installMenu({ window: () => mainWindow, newWindow: createWindow, isDev: !app.isPackaged });
  registerPrintHandlers(() => mainWindow);
  registerHardwareHandlers((sender) => BrowserWindow.fromWebContents(sender) !== null, () => mainWindow);
  const clock = registerDeviceHandlers(() => mainWindow, loadIdleLockMinutes());
  registerAppProtocol(loadApiOrigin(), (header) => clock.note(header));
  createWindow();
  initUpdater(() => mainWindow);
  app.on("activate", () => {
    if (BrowserWindow.getAllWindows().length === 0) createWindow();
  });
});

app.on("second-instance", () => {
  if (mainWindow) {
    if (mainWindow.isMinimized()) mainWindow.restore();
    mainWindow.focus();
  }
});
app.on("window-all-closed", () => {
  if (process.platform !== "darwin") app.quit();
});
