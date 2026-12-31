import { app, BrowserWindow, ipcMain, nativeTheme, net, protocol, session, shell, systemPreferences, type WebContents } from "electron";
import { readFile } from "node:fs/promises";
import { join } from "node:path";
import { loadApiOrigin, loadIdleLockMinutes } from "./config";
import { registerDeviceHandlers } from "../devices/register";
import { initUpdater } from "../updater";
import { registerHardwareHandlers } from "../devices/hardware/register";
import { registerPrintHandlers } from "../devices/printer/silentPrint";
import { registerClosedAlerts, type ClosedAlerts } from "./closedAlerts";
import { askPasskey, cancelPasskey, parsePasskeyRequest } from "./passkey";
import { installMenu } from "./menu";
import { allowsPermission, CSP, openingOf } from "./security";
import { openSignIn, signInKey } from "./signIn";
import { readSettings, writeSetting } from "./settings";
import { contentType, resolveStaticFile } from "./staticPath";
import { loadWebOrigin, registerWebAddress } from "./webAddress";

/**
 * The window loads the apps/web static export through a private `meno://app` origin (not file://), so absolute
 * `/_next/...` assets, deep links and refresh behave exactly as under Nginx. `/api/*` is forwarded to marunthagam-api, which
 * keeps the browser code unchanged ("" = same origin) and the refresh cookie first-party. Nothing remote is loaded.
 */
// The product is Marunthagam. This older name stays because it names the data folder (settings, sign-in, waiting bills) and the
// entry in the OS keystore that opens them: with another name a computer would lose both. Nobody is shown it.
app.setName("MENO");
app.setAboutPanelOptions({ applicationName: "Marunthagam" });

const SCHEME = "meno";
const ORIGIN = `${SCHEME}://app`;
const devUrl = app.isPackaged ? undefined : process.env.MENO_DESKTOP_DEV_URL;
// Packaged: web build copied to resources/web by the packaging step (Jeeva). Dev: the monorepo build output.
const webRoot = app.isPackaged ? join(process.resourcesPath, "web") : join(__dirname, "..", "..", "..", "web", "out");

protocol.registerSchemesAsPrivileged([{ scheme: SCHEME, privileges: { standard: true, secure: true, supportFetchAPI: true, codeCache: true } }]);

// Must be decided before the app is ready. Drawing then runs on the processor, with no graphics driver involved.
if (readSettings().lightGraphics === true) app.disableHardwareAcceleration();

if (!app.requestSingleInstanceLock()) app.quit();

let mainWindow: BrowserWindow | null = null;
let closedAlerts: ClosedAlerts | null = null;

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
    // Read directly: a second trip through the network process for every chunk is what made pages slow to open.
    const headers = { "Content-Type": contentType(hit.file), "Content-Security-Policy": CSP, "X-Content-Type-Options": "nosniff" };
    return new Response(new Uint8Array(await readFile(hit.file)), { status: hit.status, headers });
  });
}

/** The page's own background (packages/ui tokens, --paper), so the window can show before the page has drawn. */
const PAPER = { light: "#fbfbfa", dark: "#111213" };
const isAppUrl = (u: string) => u.startsWith(`${ORIGIN}/`) || (devUrl !== undefined && u.startsWith(devUrl));

function createWindow(start?: string): void {
  const win = new BrowserWindow({
    width: 1440,
    height: 900,
    minWidth: 1024,
    minHeight: 640,
    backgroundColor: readSettings().dark === true || (readSettings().dark === undefined && nativeTheme.shouldUseDarkColors) ? PAPER.dark : PAPER.light,
    title: "Marunthagam",
    webPreferences: {
      preload: join(__dirname, "..", "preload", "index.js"),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
      webSecurity: true,
      spellcheck: false, // medicine names and codes: a dictionary only costs memory
    },
  });
  mainWindow = win;
  // The page keeps its light or dark choice for itself; the next window needs it before there is a page.
  win.webContents.on("did-finish-load", () => {
    void win.webContents.executeJavaScript(`document.documentElement.classList.contains("dark")`).then((dark: unknown) => {
      if (readSettings().dark !== dark) writeSetting("dark", dark === true);
    }, () => undefined);
  });
  win.on("focus", () => (mainWindow = win));
  win.on("closed", () => {
    if (mainWindow === win) mainWindow = BrowserWindow.getAllWindows().find((w) => w !== win) ?? null;
  });
  // Never let the window leave the app: its own pages open in another window, web links in the system browser.
  win.webContents.setWindowOpenHandler(({ url }) => {
    const opening = openingOf(url, isAppUrl);
    if (opening.kind === "window") createWindow(opening.url);
    else if (opening.kind === "browser") void shell.openExternal(opening.url);
    return { action: "deny" };
  });
  win.webContents.on("will-navigate", (e, url) => {
    const key = isAppUrl(url) ? signInKey(url) : null;
    if (key) {
      e.preventDefault();
      openSignIn(loadApiOrigin(), key, win, (path) => void win.loadURL(`${devUrl ?? ORIGIN}${path}`));
      return;
    }
    if (!isAppUrl(url)) {
      e.preventDefault();
      if (/^https?:\/\//.test(url)) void shell.openExternal(url);
    }
  });
  const url = start ?? devUrl ?? `${ORIGIN}/`;
  void (closedAlerts?.beforeWindow() ?? Promise.resolve()).then(() => {
    if (!win.isDestroyed()) void win.loadURL(url);
  });
}

/** The open window comes to the front; with none, a new one opens at `url`. */
function showWindow(url?: string): void {
  if (!mainWindow) return createWindow(url);
  if (mainWindow.isMinimized()) mainWindow.restore();
  mainWindow.focus();
}

app.whenReady().then(() => {
  session.defaultSession.setPermissionRequestHandler((wc, permission, cb, details) => {
    const types = "mediaTypes" in details ? details.mediaTypes : undefined;
    const allowed = allowsPermission(permission, isAppUrl(details.requestingUrl) && isAppUrl(wc.getURL()), types);
    // macOS asks the person once for the camera itself.
    if (allowed && permission === "media" && process.platform === "darwin") void systemPreferences.askForMediaAccess("camera").then(cb, () => cb(false));
    else cb(allowed);
  });
  installMenu({ window: () => mainWindow, newWindow: () => createWindow(), isDev: !app.isPackaged });
  registerPrintHandlers(() => mainWindow);
  registerHardwareHandlers((sender) => BrowserWindow.fromWebContents(sender) !== null, () => mainWindow);
  const fromApp = (sender: WebContents) => BrowserWindow.fromWebContents(sender) !== null && isAppUrl(sender.getURL());
  const device = registerDeviceHandlers(() => mainWindow, loadIdleLockMinutes(), () => closedAlerts?.idle());
  closedAlerts = registerClosedAlerts({ apiOrigin: loadApiOrigin(), deviceId: device.id, forgetSession: device.forgetSession, open: (route) => showWindow(`${devUrl ?? ORIGIN}${route}`), fromApp });
  ipcMain.handle("meno:passkey-ask", async (e, raw: unknown) => {
    const request = fromApp(e.sender) ? parsePasskeyRequest(raw) : null;
    if (!request) return { ok: false, reason: "failed" };
    const result = await askPasskey(request, loadWebOrigin(), (url) => shell.openExternal(url));
    if (result.ok) BrowserWindow.fromWebContents(e.sender)?.focus();
    return result;
  });
  ipcMain.on("meno:passkey-cancel", (e) => fromApp(e.sender) && cancelPasskey());
  registerWebAddress(fromApp, loadApiOrigin());
  registerAppProtocol(loadApiOrigin(), (header) => device.clock.note(header));
  // The secure connection to the server is made while the page loads, so its first question doesn't wait for it.
  session.defaultSession.preconnect({ url: loadApiOrigin(), numSockets: 2 });
  createWindow();
  // After the window is up: checking for an update can wait, the counter can't.
  setTimeout(() => void initUpdater(() => mainWindow), 10_000).unref();
  app.on("activate", () => {
    if (BrowserWindow.getAllWindows().length === 0) createWindow();
  });
});

app.on("second-instance", () => {
  showWindow();
});
app.on("window-all-closed", () => {
  if (closedAlerts?.lastWindowClosed()) return;
  if (process.platform !== "darwin") app.quit();
});
