import { app } from "electron";
import { existsSync, readFileSync } from "node:fs";
import { join } from "node:path";

/** Used only when nothing is configured or built in: a marunthagam-api on this machine (developers). Never a hosted address. */
export const DEFAULT_API_URL = "http://localhost:8080";

/** Accepts an http(s) origin only; returns it without path or trailing slash, or null. */
export function parseApiOrigin(value: unknown): string | null {
  if (typeof value !== "string" || value.trim() === "") return null;
  try {
    const u = new URL(value.trim());
    if (u.protocol !== "https:" && u.protocol !== "http:") return null;
    return u.origin;
  } catch {
    return null;
  }
}

/**
 * Where marunthagam-api lives. Order: MENO_API_URL env, then `config.json` in the app's user-data folder
 * (`{ "apiUrl": "https://…" }`, written by IT or the installer), then the address the release was built for, then the
 * local default. No secrets here.
 */
/** Minutes of no keyboard or mouse before the app signs out (SEC-09). `config.json` `idleLockMinutes`; 0 switches it off. */
export function parseIdleLockMinutes(value: unknown): number {
  return typeof value === "number" && Number.isInteger(value) && value >= 0 && value <= 480 ? value : DEFAULT_IDLE_LOCK_MINUTES;
}
export const DEFAULT_IDLE_LOCK_MINUTES = 15;

export function loadIdleLockMinutes(): number {
  const file = join(app.getPath("userData"), "config.json");
  try {
    return parseIdleLockMinutes(existsSync(file) ? (JSON.parse(readFileSync(file, "utf8")) as { idleLockMinutes?: unknown }).idleLockMinutes : undefined);
  } catch {
    return DEFAULT_IDLE_LOCK_MINUTES;
  }
}

/** What the release build put in the app's package.json (`-c.extraMetadata.…`): which server this installer is for. */
export function builtIn(name: "menoApiUrl" | "menoWebUrl"): string | null {
  try {
    return parseApiOrigin((JSON.parse(readFileSync(join(app.getAppPath(), "package.json"), "utf8")) as Record<string, unknown>)[name]);
  } catch {
    return null;
  }
}

export function loadApiOrigin(): string {
  const fromEnv = parseApiOrigin(process.env.MENO_API_URL);
  if (fromEnv) return fromEnv;
  const file = join(app.getPath("userData"), "config.json");
  if (existsSync(file)) {
    try {
      const fromFile = parseApiOrigin((JSON.parse(readFileSync(file, "utf8")) as { apiUrl?: unknown }).apiUrl);
      if (fromFile) return fromFile;
    } catch {
      /* unreadable config: fall through to the default rather than failing to start */
    }
  }
  return builtIn("menoApiUrl") ?? DEFAULT_API_URL;
}
