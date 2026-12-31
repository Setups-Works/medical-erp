import { BrowserWindow, session } from "electron";

/**
 * Single sign-on (PLT-33) in the desktop app. The company's sign-in page is a web page, so it gets a window of its own: no
 * preload, no Node, nothing of ours in it. It starts on marunthagam-api's real address; when the API has checked the answer
 * it sets the same sign-in cookie the app already uses, and this window closes before the web app would open in it.
 */
const START = /^\/api\/v1\/auth\/sso\/([A-Za-z0-9_-]{1,32})\/start$/;
const CALLBACK = /^\/api\/v1\/auth\/sso\/(oidc\/callback|saml\/[A-Za-z0-9_-]{1,32}\/acs)$/;

const parse = (url: string): URL | null => {
  try {
    return new URL(url);
  } catch {
    return null;
  }
};

/** The business's sign-in key when the app is about to open the start address, else null. */
export const signInKey = (url: string): string | null => START.exec(parse(url)?.pathname ?? "")?.[1] ?? null;

/** Where the app goes after the API's answer to the round trip; null while it is still under way. */
export function signInResult(from: string, to: string, apiOrigin: string): string | null {
  const answered = parse(from);
  const next = parse(to);
  if (!answered || !next || answered.origin !== apiOrigin || !CALLBACK.test(answered.pathname)) return null;
  if (next.pathname === "/dashboard/") return "/dashboard/";
  const key = next.searchParams.get("sso") ?? "";
  const error = next.searchParams.get("ssoError") ?? "";
  const safe = (v: string) => (/^[A-Za-z0-9_-]{1,64}$/.test(v) ? v : "");
  return `/login/?${safe(key) ? `sso=${safe(key)}&` : ""}ssoError=${safe(error) || "UNKNOWN"}`;
}

let open: BrowserWindow | null = null;

export function openSignIn(apiOrigin: string, key: string, parent: BrowserWindow, done: (path: string) => void): void {
  open?.close();
  const win = new BrowserWindow({
    parent,
    width: 560,
    height: 760,
    title: "Sign in",
    autoHideMenuBar: true,
    webPreferences: { contextIsolation: true, nodeIntegration: false, sandbox: true, webSecurity: true },
  });
  open = win;
  const requests = session.defaultSession.webRequest;
  requests.onBeforeRedirect({ urls: [`${apiOrigin}/api/v1/auth/sso/*`] }, (details) => {
    if (win.isDestroyed() || details.webContentsId !== win.webContents.id) return;
    const path = signInResult(details.url, details.redirectURL, apiOrigin);
    if (!path) return;
    win.close();
    done(path);
  });
  win.on("closed", () => {
    requests.onBeforeRedirect(null);
    if (open === win) open = null;
  });
  // The sign-in page may move between web addresses only, and may not open further windows.
  win.webContents.setWindowOpenHandler(() => ({ action: "deny" }));
  win.webContents.on("will-navigate", (e, url) => {
    if (!/^https?:\/\//.test(url)) e.preventDefault();
  });
  void win.loadURL(`${apiOrigin}/api/v1/auth/sso/${key}/start`).catch(() => undefined);
}
