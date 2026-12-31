import { app } from "electron";
import { existsSync, readFileSync, renameSync, writeFileSync } from "node:fs";
import { join } from "node:path";

/** This computer's own settings (`config.json` in the user-data folder). IT may write it by hand, so other keys are kept. */
const file = () => join(app.getPath("userData"), "config.json");

export function readSettings(): Record<string, unknown> {
  try {
    const value: unknown = existsSync(file()) ? JSON.parse(readFileSync(file(), "utf8")) : {};
    return value && typeof value === "object" && !Array.isArray(value) ? (value as Record<string, unknown>) : {};
  } catch {
    return {};
  }
}

/** `undefined` removes a setting. Written beside and renamed, so a power cut never leaves half a file. */
export function writeSetting(key: string, value: string | number | boolean | undefined): void {
  const next = { ...readSettings(), [key]: value };
  writeFileSync(`${file()}.tmp`, `${JSON.stringify(next, null, 2)}\n`);
  renameSync(`${file()}.tmp`, file());
}
