/** What the app's window may load, open and ask for. Plain data and functions, so they are tested without Electron. */

/** Everything comes from the app itself. `wasm-unsafe-eval` lets the bill reader's text recognition run (PUR-16); it does not allow eval of script. */
export const CSP = [
  "default-src 'self'",
  "script-src 'self' 'unsafe-inline' 'wasm-unsafe-eval'", // Next inlines its hydration bootstrap
  "style-src 'self' 'unsafe-inline'",
  "img-src 'self' data: blob:",
  "font-src 'self' data:",
  "connect-src 'self'",
  "object-src 'none'",
  "base-uri 'self'",
  "frame-ancestors 'none'",
].join("; ");

/**
 * Browser powers the web app uses: copying to the clipboard, its own notices, and the camera to read a barcode. Only for
 * the app's own pages, and never the microphone. Everything else (position, USB, serial, MIDI…) stays refused.
 */
export function allowsPermission(permission: string, fromApp: boolean, mediaTypes?: readonly string[]): boolean {
  if (!fromApp) return false;
  if (permission === "media") return mediaTypes !== undefined && mediaTypes.length > 0 && mediaTypes.every((t) => t === "video");
  return permission === "clipboard-sanitized-write" || permission === "notifications";
}

export type Opening = { kind: "window"; url: string } | { kind: "browser"; url: string } | { kind: "none" };

/** Where a link that opens a new tab goes: the app's own page in another window, a web link in the system browser. */
export function openingOf(url: string, isAppUrl: (u: string) => boolean): Opening {
  if (isAppUrl(url)) return { kind: "window", url };
  return /^https?:\/\//.test(url) ? { kind: "browser", url } : { kind: "none" };
}
